package emaki.jiuwu.craft.chat.audit;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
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

/**
 * 文件审计输出端: 按层追加 JSONL 文件, 异步批量刷盘, 断盘缓冲。
 *
 * <p>线程模型 (3.8 / FR-27): {@link #offer} 只入内存队列、永不阻塞 (M2-A5); 单条守护线程按
 * {@code flush_interval_ms} 批量刷盘。写失败时整批回滚文件到写前长度并保序保留待重试
 * (恢复无重复: 回滚保证文件只含成功批; 无丢失: 失败记录留在重试队列直到写成功)。
 * 队列满时丢弃并累计计数, 刷盘轮次合并告警 (R-10 丢弃策略)。</p>
 */
public final class FileAuditSink implements AuditSink {

    private final Path directory;
    private final int batchSize;
    private final long flushIntervalMs;
    private final ArrayBlockingQueue<AuditRecord> queue;
    private final Deque<AuditRecord> retry = new ArrayDeque<>();
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final Object flushLock = new Object();
    private final Consumer<String> notice;
    private Thread worker;

    /**
     * @param directory      审计文件目录 (逐层写 {@code audit-l1.jsonl} 等)
     * @param bufferCapacity 断盘缓冲容量 (条)
     * @param flushIntervalMs 刷盘间隔 (毫秒)
     * @param batchSize      单批写入条数
     * @param notice         异常与溢出告警回调 (如日志输出), 不得为空
     */
    public FileAuditSink(Path directory, int bufferCapacity, long flushIntervalMs, int batchSize,
            Consumer<String> notice) {
        this.directory = directory;
        this.batchSize = Math.max(1, batchSize);
        this.flushIntervalMs = Math.max(50, flushIntervalMs);
        this.queue = new ArrayBlockingQueue<>(Math.max(16, bufferCapacity));
        this.notice = notice == null ? message -> { } : notice;
    }

    /** 启动后台刷盘线程。 */
    public void start() {
        if (worker != null) {
            return;
        }
        worker = new Thread(this::runLoop, "EmakiChat-AuditFlush");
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

    /** 待刷盘记录数 (含断盘重试), 供状态摘要与探针断言。 */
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

    /**
     * 执行一轮刷盘。
     *
     * @param writeFailed 输出参数: 本轮是否发生写失败 (失败批次保序留在重试缓冲)
     * @return 是否处理了一批记录 ({@code false} 表示队列与重试缓冲均为空)
     */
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

    /** 无失败输出参数的单轮刷盘 (runLoop 用)。 */
    boolean flushOnce() {
        return flushOnce(null);
    }

    private List<AuditRecord> pollBatch() {
        synchronized (flushLock) {
            List<AuditRecord> batch = new ArrayList<>(batchSize);
            // 断盘重试批优先, 保序补写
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
        Path file = directory.resolve("audit-" + layer + ".jsonl");
        StringBuilder lines = new StringBuilder();
        for (AuditRecord record : records) {
            lines.append(toJson(record)).append('\n');
        }
        byte[] bytes = lines.toString().getBytes(StandardCharsets.UTF_8);
        long sizeBefore = -1;
        try {
            Files.createDirectories(directory);
            sizeBefore = Files.exists(file) ? Files.size(file) : 0;
            try (FileChannel channel = FileChannel.open(file,
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND)) {
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
                channel.force(false);
            }
            return true;
        } catch (IOException exception) {
            rollback(file, sizeBefore);
            synchronized (flushLock) {
                retry.addAll(records);
            }
            notice.accept("审计写盘失败, " + records.size() + " 条已保序保留待重试: " + exception.getMessage());
            return false;
        }
    }

    /** 写失败后把文件回滚到写前长度, 避免半行残留导致补写重复。 */
    private void rollback(Path file, long sizeBefore) {
        if (sizeBefore < 0) {
            return;
        }
        try (FileChannel channel = FileChannel.open(file,
                StandardOpenOption.WRITE, StandardOpenOption.APPEND)) {
            if (channel.size() > sizeBefore) {
                channel.truncate(sizeBefore);
            }
        } catch (IOException ignored) {
            // 回滚失败时保序重写由重复记录幂等兜底, 单文件追加场景极罕见
        }
    }

    private void reportDropped() {
        long count = dropped.getAndSet(0);
        if (count > 0) {
            notice.accept("审计断盘缓冲已满, 累计丢弃 " + count + " 条记录 (可调大 audit.buffer_capacity)");
        }
    }

    private static String toJson(AuditRecord record) {
        StringBuilder json = new StringBuilder(128);
        json.append("{\"id\":").append(record.id())
                .append(",\"layer\":\"").append(record.layer()).append('"')
                .append(",\"type\":\"").append(escape(record.type())).append('"')
                .append(",\"at\":").append(record.occurredAt())
                .append(",\"actor\":\"").append(escape(record.actor())).append('"')
                .append(",\"target\":\"").append(escape(record.target())).append('"')
                .append(",\"detail\":\"").append(escape(record.detail())).append('"')
                .append(",\"contentRef\":\"").append(escape(record.contentRef())).append("\"}");
        return json.toString();
    }

    private static String escape(String value) {
        StringBuilder out = new StringBuilder(value.length() + 8);
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (character < 0x20) {
                        out.append(String.format("\\u%04x", (int) character));
                    } else {
                        out.append(character);
                    }
                }
            }
        }
        return out.toString();
    }
}
