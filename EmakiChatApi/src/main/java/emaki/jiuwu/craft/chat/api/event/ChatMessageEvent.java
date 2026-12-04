package emaki.jiuwu.craft.chat.api.event;

import emaki.jiuwu.craft.chat.api.message.ChatMessage;

/**
 * 频道消息投递事件: 一条消息成功投递到会话后派发。
 *
 * <p><strong>调用示例:</strong></p>
 * <pre>{@code
 * EmakiChatApi.events().subscribe("global", event -> {
 *     if (event instanceof ChatMessageEvent messageEvent) {
 *         logger.info("[global] " + messageEvent.message().senderName()
 *                 + ": " + messageEvent.message().content());
 *     }
 * });
 * }</pre>
 */
public final class ChatMessageEvent extends ChatEvent {

    private final ChatMessage message;

    /**
     * @param message   被投递的消息快照
     * @param timestamp 发生时刻 (epoch millis)
     */
    public ChatMessageEvent(ChatMessage message, long timestamp) {
        super(message.chatId(), timestamp);
        this.message = message;
    }

    /** {@return 被投递的消息快照} */
    public ChatMessage message() {
        return message;
    }
}
