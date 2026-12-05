package emaki.jiuwu.craft.chat.audit;

import java.util.concurrent.atomic.AtomicLong;

public final class AuditService {

    private final AuditSink sink;
    private final AtomicLong sequence = new AtomicLong();

    public AuditService(AuditSink sink) {
        this.sink = sink;
    }

    public void seed(long persistedMaxId) {
        sequence.updateAndGet(current -> Math.max(current, persistedMaxId));
    }

    public void logL1(String type, String actor, String target, String detail) {
        sink.offer(new AuditRecord(sequence.incrementAndGet(), "L1", type,
                System.currentTimeMillis(), actor, target, detail, ""));
    }

    public void logL2(String type, String actor, String target, String detail, long contentRef) {
        sink.offer(new AuditRecord(sequence.incrementAndGet(), "L2", type,
                System.currentTimeMillis(), actor, target, detail, contentRef > 0 ? String.valueOf(contentRef) : ""));
    }

    public void logL3(String type, String actor, String target, String detail) {
        sink.offer(new AuditRecord(sequence.incrementAndGet(), "L3", type,
                System.currentTimeMillis(), actor, target, detail, ""));
    }

    public long logL4(String type, String actor, String target, String content) {
        long id = sequence.incrementAndGet();
        sink.offer(new AuditRecord(id, "L4", type, System.currentTimeMillis(), actor, target, content, ""));
        return id;
    }

    public long nextId() {
        return sequence.incrementAndGet();
    }

    public void flush() {
        sink.flush();
    }

    public int pendingCount() {
        if (sink instanceof DbAuditSink db) {
            return db.pendingCount();
        }
        if (sink instanceof FileAuditSink file) {
            return file.pendingCount();
        }
        return 0;
    }

    public long droppedCount() {
        if (sink instanceof DbAuditSink db) {
            return db.droppedCount();
        }
        if (sink instanceof FileAuditSink file) {
            return file.droppedCount();
        }
        return 0;
    }

    public void close() {
        sink.close();
    }
}
