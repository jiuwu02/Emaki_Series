package emaki.jiuwu.craft.chat.audit;

/**
 * 审计记录输出端。
 *
 * <p>M2 落滚动 JSONL 文件 (断盘缓冲、先记后删), M4 落四张数据库表时切换实现,
 * 上游写入方不感知 (R-11 审计退化文件的应对路径)。</p>
 */
public interface AuditSink {

    /**
     * 非阻塞提交一条记录。聊天事件回调中调用本方法不得阻塞 (T-06 / M2-A5);
     * 队列满时允许丢弃, 由实现计数并告警 (R-10 丢弃策略)。
     */
    void offer(AuditRecord record);

    /** 同步刷盘并等待完成 (停机收尾与探针验证用)。 */
    void flush();

    /** {@return 待刷盘记录数 (含断盘重试), 供状态摘要与探针断言} */
    int pendingCount();

    /** 停止后台刷盘并释放资源; 未写入的记录尽力落盘。 */
    void close();
}
