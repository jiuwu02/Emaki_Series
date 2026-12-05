package emaki.jiuwu.craft.chat.audit;

import java.util.concurrent.atomic.AtomicLong;

/**
 * 审计编排: 分配全局递增序列号并按层组装 {@link AuditRecord} 提交给 {@link AuditSink}。
 */
public final class AuditService {

    private final AuditSink sink;
    private final AtomicLong sequence = new AtomicLong();

    public AuditService(AuditSink sink) {
        this.sink = sink;
    }

    /**
     * 重启后以持久化的最大序列号播种, 避免 id 从 1 重来与既有行冲突
     * (DB 侧 {@code INSERT IGNORE} 会把冲突行静默丢弃, 造成重启后审计丢失)。
     */
    public void seed(long persistedMaxId) {
        sequence.updateAndGet(current -> Math.max(current, persistedMaxId));
    }

    /** L1 管理动作: 禁言施加/解除/到期、频道增删改等。 */
    public void logL1(String type, String actor, String target, String detail) {
        sink.offer(new AuditRecord(sequence.incrementAndGet(), "L1", type,
                System.currentTimeMillis(), actor, target, detail, ""));
    }

    /** L2 审核拦截: 违禁词命中与处置; {@code contentRef} 为对应 L4 记录的序列号文本。 */
    public void logL2(String type, String actor, String target, String detail, long contentRef) {
        sink.offer(new AuditRecord(sequence.incrementAndGet(), "L2", type,
                System.currentTimeMillis(), actor, target, detail, contentRef > 0 ? String.valueOf(contentRef) : ""));
    }

    /**
     * L3 私聊: 投递、回复、忽略变更。
     */
    public void logL3(String type, String actor, String target, String detail) {
        sink.offer(new AuditRecord(sequence.incrementAndGet(), "L3", type,
                System.currentTimeMillis(), actor, target, detail, ""));
    }

    /**
     * L4 公屏原文: 频道消息正文 (含被拦截消息, 见 3.6 核心区分)。
     *
     * @return 本次分配的序列号, 供 L2 记录以 contentRef 引用
     */
    public long logL4(String type, String actor, String target, String content) {
        long id = sequence.incrementAndGet();
        sink.offer(new AuditRecord(id, "L4", type, System.currentTimeMillis(), actor, target, content, ""));
        return id;
    }

    /** 只分配序列号不写记录 (L4 被完全丢弃时供 L2 引用占位)。 */
    public long nextId() {
        return sequence.incrementAndGet();
    }

    public void flush() {
        sink.flush();
    }

    /** 断盘诊断: 待写缓冲条数 (含重试); 非缓冲型 sink 返回 0。 */
    public int pendingCount() {
        if (sink instanceof DbAuditSink db) {
            return db.pendingCount();
        }
        if (sink instanceof FileAuditSink file) {
            return file.pendingCount();
        }
        return 0;
    }

    /** 断盘诊断: 累计丢弃条数。 */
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
