package emaki.jiuwu.craft.chat.api.session;

import java.util.List;

import emaki.jiuwu.craft.chat.api.result.ApiErrorCode;
import emaki.jiuwu.craft.chat.api.result.Result;

/**
 * 会话 (频道) 状态查询与资源释放。
 *
 * <p><strong>调用示例 — 状态查询:</strong></p>
 * <pre>{@code
 * Result<ChatSessionView> result = EmakiChatApi.sessions().session("global");
 * if (result.success()) {
 *     ChatSessionView view = result.value();
 *     logger.info(view.chatId() + " 启用=" + view.enabled() + " 接收者=" + view.receivers());
 * }
 * }</pre>
 *
 * <p><strong>调用示例 — 资源释放:</strong></p>
 * <pre>{@code
 * // 插件停用时释放自己绑定到 "global" 的全部会话资源 (事件/回调/队列)
 * Result<Integer> released = EmakiChatApi.sessions().release("global");
 * }</pre>
 */
public interface ChatSessionService {

    /**
     * 查询单个会话状态快照。
     *
     * @param chatId 会话/频道 id; 不得为 {@code null} 或空白
     * @return 成功携带 {@link ChatSessionView}; 频道不存在返回 {@link ApiErrorCode#NOT_FOUND}
     */
    Result<ChatSessionView> session(String chatId);

    /**
     * 列出全部会话状态快照。
     *
     * @return 成功携带全部会话视图 (按 id 排序); 永不为空列表
     */
    Result<List<ChatSessionView>> sessions();

    /**
     * 释放会话的全部 API 资源: 取消该会话绑定的事件监听器、回调任务, 清空待投递消息队列。
     *
     * <p>与 {@code ChatEventBus#cancelChatEvents} 的区别: 本方法额外清空消息队列,
     * 语义为「该会话不再持有本插件的任何外部资源」。频道本身不受影响 (不停用、不删除)。</p>
     *
     * @param chatId 会话/频道 id
     * @return 成功携带释放的资源总数 (监听器+任务+队列消息); 会话不存在返回
     *         {@link ApiErrorCode#NOT_FOUND}
     */
    Result<Integer> release(String chatId);
}
