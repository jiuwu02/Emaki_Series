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

    public FileAuditSink(Path directory, int bufferCapacity, long flushIntervalMs, int batchSize,
            Consumer<String> notice) {
        this.directory = directory;
        this.batchSize = Math.max(1, batchSize);
        this.flushIntervalMs = Math.max(50, flushIntervalMs);
        this.queue = new ArrayBlockingQueue<>(Math.max(16, bufferCapacity));
        this.notice = notice == null ? message -> { } : notice;
    }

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

    public int pendingCount() {
        synchronized (flushLock) {
            return queue.size() + retry.size();
        }
    }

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

    boolean flushOnce() {
        return flushOnce(null);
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
