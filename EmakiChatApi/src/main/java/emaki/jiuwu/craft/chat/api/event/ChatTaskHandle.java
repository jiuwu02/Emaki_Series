package emaki.jiuwu.craft.chat.api.event;

/**
 * 会话回调任务句柄: 代表一次 {@code ChatEventBus#schedule} 的定时回调。
 *
 * <p>任务归属指定会话, 可被 {@link #cancel()} 取消, 也会被 {@code cancelChatEvents(chatId)}
 * / {@code sessions().release(chatId)} 连带取消。一次性任务执行完毕后自动失效。</p>
 */
public interface ChatTaskHandle extends AutoCloseable {

    /** {@return 任务归属的会话 id} */
    String chatId();

    /** {@return 任务是否仍在排期 (未取消且未执行完毕)} */
    boolean active();

    /** 取消任务 (幂等; 已执行完的一次性任务调用无副作用)。 */
    void cancel();

    /** 等价于 {@link #cancel()}。 */
    @Override
    default void close() {
        cancel();
    }
}
