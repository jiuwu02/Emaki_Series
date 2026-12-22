package emaki.jiuwu.craft.chat.api;

import emaki.jiuwu.craft.chat.api.event.ChatEventBus;
import emaki.jiuwu.craft.chat.api.message.MessageQueueService;
import emaki.jiuwu.craft.chat.api.session.ChatSessionService;
import emaki.jiuwu.craft.chat.api.tag.ChatTagService;

/**
 * EmakiChat 运行时向 API 层安装的服务桥 (由 EmakiChat 插件在启用时安装)
 *
 * <p>外部插件不实现本接口; 仅 {@link EmakiChatApi} 使用它持有运行时服务引用</p>
 */
public interface EmakiChatApiBridge {

    /** {@return 会话状态查询与资源释放} */
    ChatSessionService sessions();

    /** {@return 会话消息队列管理} */
    MessageQueueService messages();

    /** {@return 会话事件订阅与取消} */
    ChatEventBus events();

    /** {@return owner-scoped dynamic chat tag registration and rendering} */
    ChatTagService tags();
}
