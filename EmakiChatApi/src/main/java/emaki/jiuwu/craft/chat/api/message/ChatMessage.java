package emaki.jiuwu.craft.chat.api.message;

import java.util.UUID;

/**
 * 一条可投递的聊天消息 (API 入队/事件载荷)。
 *
 * @param id          消息 id (入队时分配, 全局唯一)
 * @param chatId      目标会话/频道 id
 * @param sender      发送者玩家 UUID; 系统消息为 {@code null}
 * @param senderName  发送者显示名
 * @param content     消息正文 (纯文本, 投递时按频道格式渲染)
 * @param createdAt   入队时刻 (epoch millis)
 * @param scheduledAt 计划投递时刻 (epoch millis); 立即投递等于 {@code createdAt}
 */
public record ChatMessage(String id, String chatId, UUID sender, String senderName,
        String content, long createdAt, long scheduledAt) {

    public ChatMessage {
        id = id == null ? "" : id;
        chatId = chatId == null ? "" : chatId;
        senderName = senderName == null ? "" : senderName;
        content = content == null ? "" : content;
    }
}
