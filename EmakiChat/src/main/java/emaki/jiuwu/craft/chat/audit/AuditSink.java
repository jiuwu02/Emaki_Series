package emaki.jiuwu.craft.chat.audit;

/**
 * 审计记录输出端。
 *
 * <p>先落滚动 JSONL 文件 (断盘缓冲、先记后删), 落库能力就绪后切换为数据库实现,
 * 上游写入方不感知。</p>
 */
public interface AuditSink {

    /**
     * 非阻塞提交一条记录。聊天事件回调中调用本方法不得阻塞;
     * 队列满时允许丢弃, 由实现计数并告警。
     */
    void offer(AuditRecord record);

    /** 同步刷盘并等待完成 (停机收尾与探针验证用)。 */
    void flush();

    /** {@return 待刷盘记录数 (含断盘重试), 供状态摘要与探针断言} */
    int pendingCount();

    /** 停止后台刷盘并释放资源; 未写入的记录尽力落盘。 */
    void close();
}
