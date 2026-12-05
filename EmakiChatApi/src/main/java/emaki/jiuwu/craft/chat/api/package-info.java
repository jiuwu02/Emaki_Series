/**
 * EmakiChat 对外公开契约包
 *
 * <p>本包承载 EmakiChat 聊天治理模块向其他插件暴露的稳定 API: 统一响应
 * ({@link emaki.jiuwu.craft.chat.api.result.Result} + 错误码), 会话状态查询与资源释放
 * ({@link emaki.jiuwu.craft.chat.api.session.ChatSessionService}), 消息队列管理
 * ({@link emaki.jiuwu.craft.chat.api.message.MessageQueueService}), 事件订阅与取消
 * ({@link emaki.jiuwu.craft.chat.api.event.ChatEventBus}, 含按 chatId 精准取消会话全部
 * 绑定事件/监听器/回调任务). 入口为 {@link emaki.jiuwu.craft.chat.api.EmakiChatApi}</p>
 *
 * <p>包内契约自 1.1.0 起稳定; 未标注 {@code @Deprecated} 的接口与记录保持二进制兼容</p>
 */
package emaki.jiuwu.craft.chat.api;
