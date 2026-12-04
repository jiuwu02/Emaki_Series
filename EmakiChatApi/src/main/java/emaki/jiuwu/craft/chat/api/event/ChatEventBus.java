package emaki.jiuwu.craft.chat.api.event;

import emaki.jiuwu.craft.chat.api.result.ApiErrorCode;
import emaki.jiuwu.craft.chat.api.result.Result;

/**
 * 会话事件订阅与取消 (含按 chatId 精准批量取消)。
 *
 * <p>订阅按会话 id 绑定: 指定 {@code chatId} 只收该会话事件; {@code "*"} 收全部会话事件。
 * 所有绑定关系与回调任务均登记在会话名下, 因此可以一次性精准取消。</p>
 *
 * <p><strong>调用示例 — 订阅与退订:</strong></p>
 * <pre>{@code
 * Subscription sub = EmakiChatApi.events()
 *         .subscribe("global", event -> handle(event)).value();
 * // ... 不再需要时
 * EmakiChatApi.events().unsubscribe(sub);
 * }</pre>
 *
 * <p><strong>调用示例 — 精准取消会话全部绑定 (核心能力):</strong></p>
 * <pre>{@code
 * // 取消 "global" 会话的全部事件监听器与回调任务, 返回取消总数
 * Result<Integer> cancelled = EmakiChatApi.events().cancelChatEvents("global");
 * }</pre>
 *
 * <p><strong>调用示例 — 会话回调任务:</strong></p>
 * <pre>{@code
 * ChatTaskHandle task = EmakiChatApi.events()
 *         .schedule("global", () -> tickSession(), 0, 20).value(); // 每秒一次
 * // 随会话取消: cancelChatEvents("global") 会连带取消该任务
 * }</pre>
 */
public interface ChatEventBus {

    /**
     * 订阅会话事件。
     *
     * @param chatId   会话 id, 或 {@code "*"} 表示全部会话; 不得为 {@code null} 或空白
     * @param listener 监听器; 不得为 {@code null}
     * @return 成功携带 {@link Subscription} 句柄; 目标会话 (非 {@code "*"}) 不存在返回
     *         {@link ApiErrorCode#NOT_FOUND}
     */
    Result<Subscription> subscribe(String chatId, ChatEventListener listener);

    /**
     * 退订单个订阅。
     *
     * @param subscription 订阅句柄; 不得为 {@code null}
     * @return 成功携带 {@code true} (已退订) / {@code false} (句柄此前已失效);
     *         句柄为 {@code null} 返回 {@link ApiErrorCode#INVALID_ARGUMENT}
     */
    Result<Boolean> unsubscribe(Subscription subscription);

    /**
     * 按会话精准取消全部绑定事件: 事件监听器、订阅关系与会话回调任务一并取消。
     *
     * <p>被取消的 {@link Subscription} / {@link ChatTaskHandle} 句柄 {@code active()}
     * 变为 {@code false}, 后续对其的操作为无副作用的幂等调用。</p>
     *
     * @param chatId 会话/频道 id; 不得为 {@code null} 或空白 (不接受 {@code "*"})
     * @return 成功携带取消的绑定总数 (监听器+任务); 会话不存在返回 {@link ApiErrorCode#NOT_FOUND}
     */
    Result<Integer> cancelChatEvents(String chatId);

    /**
     * 在会话名下注册定时回调任务。
     *
     * @param chatId       归属会话 id; 不得为 {@code null} 或空白
     * @param task         回调体; 不得为 {@code null}
     * @param delayMillis  首次执行延迟毫秒数
     * @param periodMillis 重复间隔毫秒数; {@code <= 0} 表示一次性任务
     * @return 成功携带 {@link ChatTaskHandle}; 会话不存在返回 {@link ApiErrorCode#NOT_FOUND}
     */
    Result<ChatTaskHandle> schedule(String chatId, Runnable task, long delayMillis, long periodMillis);
}
