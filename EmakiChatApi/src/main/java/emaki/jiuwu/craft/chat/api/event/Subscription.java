package emaki.jiuwu.craft.chat.api.event;

/**
 * 事件订阅句柄: 代表一次 {@code ChatEventBus#subscribe} 的绑定关系。
 *
 * <p>句柄可 {@link #close()} 显式退订, 也会被 {@code cancelChatEvents(chatId)} /
 * {@code sessions().release(chatId)} 连带取消 (届时 {@link #active()} 变为 {@code false})。</p>
 */
public interface Subscription extends AutoCloseable {

    /** {@return 订阅的会话 id; 全局订阅为 {@code "*"}} */
    String chatId();

    /** {@return 订阅是否仍然有效} */
    boolean active();

    /** 退订 (幂等; 等价于 {@code ChatEventBus#unsubscribe(this)})。 */
    @Override
    void close();
}
