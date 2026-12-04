package emaki.jiuwu.craft.chat.audit;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import emaki.jiuwu.craft.corelib.api.data.SchemaDialect;
import emaki.jiuwu.craft.corelib.api.data.TableWriter;

/**
 * 数据库审计输出端 (M4 落表): 按层批量 INSERT 进四张审计表, 异步刷盘, 断盘缓冲。
 *
 * <p>与 {@link FileAuditSink} 同骨架: {@link #offer} 只入内存队列永不阻塞 (M2-A5 语义延续),
 * 单条守护线程批量刷写; 失败整批保序保留待重试 (FR-27 恢复无重复无丢失)。幂等靠方言
 * {@code INSERT IGNORE}/{@code ON CONFLICT DO NOTHING} (id 为主键, 补写重复行变 no-op)。
 * 事务回滚由 {@link TableWriter} 批处理保证 (FR-29 失败整批回滚)。</p>
 */
public final class DbAuditSink implements AuditSink {

    private final TableWriter writer;
    private final Map<String, String> insertSql = new LinkedHashMap<>();
    private final int batchSize;
    private final long flushIntervalMs;
    private final ArrayBlockingQueue<AuditRecord> queue;
    private final Deque<AuditRecord> retry = new ArrayDeque<>();
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final Object flushLock = new Object();
    private final Consumer<String> notice;
    private Thread worker;

    public DbAuditSink(TableWriter writer, SchemaDialect dialect, int bufferCapacity,
            long flushIntervalMs, int batchSize, Consumer<String> notice) {
        this.writer = writer;
        this.batchSize = Math.max(1, batchSize);
        this.flushIntervalMs = Math.max(50, flushIntervalMs);
        this.queue = new ArrayBlockingQueue<>(Math.max(16, bufferCapacity));
        this.notice = notice == null ? message -> { } : notice;
        for (String table : AuditTableContributor.TABLES) {
            String layer = table.substring(table.length() - 2);
            insertSql.put(layer, dialect.insertIgnoreStart()
                    + " INTO " + table
                    + " (id, occurred_at, actor, target, type, detail, content_ref) VALUES (?, ?, ?, ?, ?, ?, ?)"
                    + dialect.insertIgnoreTail());
        }
    }

    /** 启动后台刷写线程。 */
    public void start() {
        if (worker != null) {
            return;
        }
        worker = new Thread(this::runLoop, "EmakiChat-AuditDbFlush");
        worker.setDaemon(true);
        worker.start();
    }

    @Override
    public void offer(AuditRecord record) {
        if (record == null || !running.get()) {
            return;
        }
        if (!queue.offer(record)) {
            dropped.incrementAndGet();
        }
    }

    @Override
    public void flush() {
        // 失败批次保留在重试缓冲即停, 避免持续断盘时死循环 (尽力刷盘语义)
        boolean[] lastWriteFailed = new boolean[]{false};
        while (flushOnce(lastWriteFailed)) {
            if (lastWriteFailed[0]) {
                return;
            }
        }
    }

    @Override
    public void close() {
        running.set(false);
        if (worker != null) {
            worker.interrupt();
            try {
                worker.join(2000);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
            worker = null;
        }
        flush();
    }

    /** 待写入记录数 (含断盘重试)。 */
    public int pendingCount() {
        synchronized (flushLock) {
            return queue.size() + retry.size();
        }
    }

    /** 本次运行累计丢弃条数。 */
    public long droppedCount() {
        return dropped.get();
    }

    private void runLoop() {
        while (running.get()) {
            try {
                Thread.sleep(flushIntervalMs);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                return;
            }
            flushOnce();
        }
    }

    /** 执行一轮刷写; 返回是否处理了一批记录。 */
    boolean flushOnce() {
        return flushOnce(null);
    }

    boolean flushOnce(boolean[] writeFailed) {
        List<AuditRecord> batch = pollBatch();
        if (batch.isEmpty()) {
            reportDropped();
            return false;
        }
        Map<String, List<AuditRecord>> byLayer = new LinkedHashMap<>();
        for (AuditRecord record : batch) {
            byLayer.computeIfAbsent(record.layer().toLowerCase(), key -> new ArrayList<>()).add(record);
        }
        for (Map.Entry<String, List<AuditRecord>> entry : byLayer.entrySet()) {
            if (!writeLayer(entry.getKey(), entry.getValue()) && writeFailed != null) {
                writeFailed[0] = true;
            }
        }
        reportDropped();
        return true;
    }

    private List<AuditRecord> pollBatch() {
        synchronized (flushLock) {
            List<AuditRecord> batch = new ArrayList<>(batchSize);
            while (!retry.isEmpty() && batch.size() < batchSize) {
                batch.add(retry.pollFirst());
            }
            if (!batch.isEmpty()) {
                return batch;
            }
            queue.drainTo(batch, batchSize);
            return batch;
        }
    }

    private boolean writeLayer(String layer, List<AuditRecord> records) {
        String sql = insertSql.get(layer);
        if (sql == null) {
            return true;
        }
        List<Object[]> rows = new ArrayList<>(records.size());
        for (AuditRecord record : records) {
            rows.add(new Object[]{record.id(), record.occurredAt(), record.actor(), record.target(),
                    record.type(), record.detail(), record.contentRef()});
        }
        try {
            writer.executeBatch(sql, rows).join();
            return true;
        } catch (Throwable exception) {
            synchronized (flushLock) {
                retry.addAll(records);
            }
            notice.accept("审计写表失败, " + records.size() + " 条已保序保留待重试: " + rootMessage(exception));
            return false;
        }
    }

    private void reportDropped() {
        long count = dropped.getAndSet(0);
        if (count > 0) {
            notice.accept("审计断盘缓冲已满, 累计丢弃 " + count + " 条记录 (可调大 audit.buffer_capacity)");
        }
    }

    private static String rootMessage(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }
}
