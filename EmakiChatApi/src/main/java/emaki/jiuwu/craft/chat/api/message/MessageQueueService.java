package emaki.jiuwu.craft.chat.api.message;

import java.util.List;
import java.util.UUID;

import emaki.jiuwu.craft.chat.api.result.ApiErrorCode;
import emaki.jiuwu.craft.chat.api.result.Result;

/**
 * 会话消息队列管理 (按会话隔离的 FIFO 待投递队列)。
 *
 * <p>外部插件可将消息入队由 EmakiChat 定时投递, 也可手动 {@link #poll} 取出自行处理。
 * 队列容量由服务端配置上限保护, 满时返回 {@link ApiErrorCode#QUEUE_FULL}。</p>
 *
 * <p><strong>调用示例 — 延迟广播:</strong></p>
 * <pre>{@code
 * // 10 秒后向 global 频道投递一条系统消息
 * Result<ChatMessage> queued = EmakiChatApi.messages()
 *         .enqueue("global", null, "系统", "服务器将在 10 秒后维护", 10_000);
 * }</pre>
 *
 * <p><strong>调用示例 — 手动消费:</strong></p>
 * <pre>{@code
 * Result<ChatMessage> next = EmakiChatApi.messages().poll("global");
 * if (next.success()) {
 *     // 自行处理队首消息
 * }
 * }</pre>
 */
public interface MessageQueueService {

    /**
     * 入队一条待投递消息 (FIFO)。
     *
     * @param chatId      目标会话/频道 id; 不得为 {@code null} 或空白
     * @param sender      发送者 UUID; 系统消息传 {@code null}
     * @param senderName  发送者显示名; 不得为 {@code null}
     * @param content     消息正文; 不得为空
     * @param delayMillis 延迟投递毫秒数; {@code 0} 表示下一轮投递立即发送
     * @return 成功携带入队后的 {@link ChatMessage} (含分配的 id); 会话不存在返回
     *         {@link ApiErrorCode#NOT_FOUND}, 队列满返回 {@link ApiErrorCode#QUEUE_FULL}
     */
    Result<ChatMessage> enqueue(String chatId, UUID sender, String senderName,
            String content, long delayMillis);

    /**
     * 查看队列长度。
     *
     * @param chatId 会话/频道 id
     * @return 成功携带待投递条数 ({@code >= 0})
     */
    Result<Long> size(String chatId);

    /**
     * 列出待投递消息快照 (队首在前, 不移除)。
     *
     * @param chatId 会话/频道 id
     * @return 成功携带待投递消息列表 (可能为空)
     */
    Result<List<ChatMessage>> pending(String chatId);

    /**
     * 取出并移除队首消息 (手动消费)。
     *
     * @param chatId 会话/频道 id
     * @return 成功携带队首消息; 队列为空返回 {@link ApiErrorCode#NOT_FOUND}
     */
    Result<ChatMessage> poll(String chatId);

    /**
     * 清空会话队列并取消其中未投递的消息。
     *
     * @param chatId 会话/频道 id
     * @return 成功携带清除的条数
     */
    Result<Integer> clear(String chatId);
}
