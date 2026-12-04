package emaki.jiuwu.craft.chat.api.event;

/**
 * 会话事件监听器函数式接口。
 *
 * <p>派发线程为 EmakiChat 处理线程, 回调内禁止长时间阻塞; 需要 Bukkit 世界/实体操作时
 * 请自行调度回对应线程。监听器内抛出的异常会被事件总线捕获并记录, 不影响其他监听器。</p>
 */
@FunctionalInterface
public interface ChatEventListener {

    /**
     * 处理一条会话事件。
     *
     * @param event 事件快照; 不为 {@code null}
     */
    void onEvent(ChatEvent event);
}
