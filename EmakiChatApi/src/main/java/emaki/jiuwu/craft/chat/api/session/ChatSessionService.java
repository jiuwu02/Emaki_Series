package emaki.jiuwu.craft.chat.api.session;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import emaki.jiuwu.craft.chat.api.result.ApiErrorCode;
import emaki.jiuwu.craft.chat.api.result.Result;

/**
 * 会话 (频道) 状态查询、资源释放与动态会话管理
 *
 * <p>会话分两类: 静态会话来自 {@code channels.yml} 的服主配置; 动态会话由外部插件经
 * {@link #register} 在运行期创建, 仅存在于内存, 不写配置文件, 注销即消失</p>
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
 *
 * <p><strong>调用示例 — 每支队伍一个专属会话:</strong></p>
 * <pre>{@code
 * String chatId = "team_" + teamId;
 * EmakiChatApi.sessions().register(chatId, teamName, ChatScope.members());
 * EmakiChatApi.sessions().addMembers(chatId, List.of(leaderId, memberId));
 * // 队伍解散时
 * EmakiChatApi.sessions().unregister(chatId);
 * }</pre>
 */
public interface ChatSessionService {

    /**
     * 查询单个会话状态快照
     *
     * @param chatId 会话/频道 id; 不得为 {@code null} 或空白
     * @return 成功携带 {@link ChatSessionView}; 频道不存在返回 {@link ApiErrorCode#NOT_FOUND}
     */
    Result<ChatSessionView> session(String chatId);

    /**
     * 列出全部会话状态快照
     *
     * @return 成功携带全部会话视图 (按 id 排序); 永不为空列表
     */
    Result<List<ChatSessionView>> sessions();

    /**
     * 释放会话的全部 API 资源: 取消该会话绑定的事件监听器, 回调任务, 清空待投递消息队列
     *
     * <p>与 {@code ChatEventBus#cancelChatEvents} 的区别: 本方法额外清空消息队列,
     * 语义为"该会话不再持有本插件的任何外部资源". 频道本身不受影响 (不停用, 不删除)</p>
     *
     * @param chatId 会话/频道 id
     * @return 成功携带释放的资源总数 (监听器+任务+队列消息); 会话不存在返回
     *         {@link ApiErrorCode#NOT_FOUND}
     */
    Result<Integer> release(String chatId);

    /**
     * 注册一个动态会话 (仅内存态, 不写入 {@code channels.yml})
     *
     * <p>动态会话供外部插件为运行期实体 (队伍 / 副本实例) 建立专属会话. 接收者由
     * {@link ChatScope#members()} 与 {@link #addMembers} 决定, 与静态频道的
     * {@code scope_type} 无关</p>
     *
     * <p>注册后该会话即可被 {@link #session} 查询、被 {@code MessageQueueService#enqueue}
     * 入队消息、被 {@code ChatEventBus} 订阅. 注销前一直有效; 服务端重启后动态会话不恢复,
     * 由拥有方在启用时重新注册</p>
     *
     * @param chatId  会话 id; 不得为 {@code null} 或空白, 不得与已有静态或动态会话同名
     * @param display 显示名, 用于回显; 空白时回退为 {@code chatId}
     * @param scope   接收者范围; 当前仅支持 {@link ChatScope#members()}
     * @return 成功携带新会话视图; id 已存在返回 {@link ApiErrorCode#ALREADY_EXISTS},
     *         参数非法返回 {@link ApiErrorCode#INVALID_ARGUMENT}
     */
    Result<ChatSessionView> register(String chatId, String display, ChatScope scope);

    /**
     * 注销一个动态会话, 连带清空其消息队列并取消全部事件订阅
     *
     * <p>静态会话不可注销 (由 {@code channels.yml} 管理). 注销不存在的会话返回
     * {@link ApiErrorCode#NOT_FOUND}; 重复注销同样返回 {@code NOT_FOUND} (幂等安全)</p>
     *
     * @param chatId 会话 id
     * @return 成功携带清理的资源总数 (监听器+任务+队列消息); 会话不存在或为静态会话返回
     *         {@link ApiErrorCode#NOT_FOUND}
     */
    Result<Integer> unregister(String chatId);

    /**
     * 向动态会话追加成员 (已存在的成员被忽略, 不重复登记)
     *
     * @param chatId    动态会话 id
     * @param playerIds 要追加的玩家 uuid 集合; {@code null} 元素被忽略
     * @return 成功携带实际新增的成员数; 会话不存在返回 {@link ApiErrorCode#NOT_FOUND},
     *         会话非成员名单范围返回 {@link ApiErrorCode#INVALID_ARGUMENT}
     */
    Result<Integer> addMembers(String chatId, Collection<UUID> playerIds);

    /**
     * 从动态会话移除成员 (不在名单中的成员被忽略)
     *
     * @param chatId    动态会话 id
     * @param playerIds 要移除的玩家 uuid 集合; {@code null} 元素被忽略
     * @return 成功携带实际移除的成员数; 会话不存在返回 {@link ApiErrorCode#NOT_FOUND},
     *         会话非成员名单范围返回 {@link ApiErrorCode#INVALID_ARGUMENT}
     */
    Result<Integer> removeMembers(String chatId, Collection<UUID> playerIds);

    /**
     * 以给定名单整体替换动态会话成员 (先清空再登记)
     *
     * <p>拥有方一次调用即可把会话成员对齐到最新状态, 无须自行比对差集. 传空集合等于清空成员,
     * 会话本身仍然存在</p>
     *
     * @param chatId    动态会话 id
     * @param playerIds 新的完整成员名单; {@code null} 元素被忽略
     * @return 成功携带替换后的成员总数; 会话不存在返回 {@link ApiErrorCode#NOT_FOUND},
     *         会话非成员名单范围返回 {@link ApiErrorCode#INVALID_ARGUMENT}
     */
    Result<Integer> setMembers(String chatId, Collection<UUID> playerIds);
}
