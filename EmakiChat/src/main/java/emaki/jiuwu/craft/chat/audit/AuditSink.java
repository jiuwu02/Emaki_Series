package emaki.jiuwu.craft.chat.audit;

public interface AuditSink {

    void offer(AuditRecord record);

    void flush();

    int pendingCount();

    void close();
}
