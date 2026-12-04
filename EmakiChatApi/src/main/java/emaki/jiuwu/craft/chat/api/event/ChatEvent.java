package emaki.jiuwu.craft.chat.api.event;

/**
 * EmakiChat 会话事件基类 (API 事件总线载荷)。
 *
 * <p>事件在 EmakiChat 内部处理线程派发, 监听器内应快速返回; 重活请自行异步。
 * 事件对象不可变, 属于派发时刻的快照。</p>
 */
public abstract class ChatEvent {

    private final String chatId;
    private final long timestamp;

    /**
     * @param chatId    事件所属会话/频道 id
     * @param timestamp 发生时刻 (epoch millis)
     */
    protected ChatEvent(String chatId, long timestamp) {
        this.chatId = chatId == null ? "" : chatId;
        this.timestamp = timestamp;
    }

    /** {@return 事件所属会话/频道 id} */
    public String chatId() {
        return chatId;
    }

    /** {@return 发生时刻 (epoch millis)} */
    public long timestamp() {
        return timestamp;
    }
}
