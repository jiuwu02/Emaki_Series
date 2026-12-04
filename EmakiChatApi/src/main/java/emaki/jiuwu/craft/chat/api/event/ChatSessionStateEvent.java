package emaki.jiuwu.craft.chat.api.event;

/**
 * 会话状态变更事件: 频道启用/停用时派发。
 *
 * <p><strong>调用示例:</strong></p>
 * <pre>{@code
 * EmakiChatApi.events().subscribe("*", event -> {
 *     if (event instanceof ChatSessionStateEvent state && !state.enabled()) {
 *         logger.warning("频道 " + state.chatId() + " 已停用");
 *     }
 * });
 * }</pre>
 */
public final class ChatSessionStateEvent extends ChatEvent {

    private final boolean enabled;

    /**
     * @param chatId    事件所属会话/频道 id
     * @param enabled   变更后是否启用
     * @param timestamp 发生时刻 (epoch millis)
     */
    public ChatSessionStateEvent(String chatId, boolean enabled, long timestamp) {
        super(chatId, timestamp);
        this.enabled = enabled;
    }

    /** {@return 变更后是否启用} */
    public boolean enabled() {
        return enabled;
    }
}
