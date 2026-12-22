package emaki.jiuwu.craft.chat.api;

import emaki.jiuwu.craft.chat.api.event.ChatEventBus;
import emaki.jiuwu.craft.chat.api.message.MessageQueueService;
import emaki.jiuwu.craft.chat.api.session.ChatSessionService;
import emaki.jiuwu.craft.chat.api.tag.ChatTagService;

/**
 * EmakiChat API 静态门面: 外部插件获取各类服务的唯一入口
 *
 * <p>依赖 EmakiChatApi 并在 {@code paper-plugin.yml} 声明对 {@code EmakiChat} 的软依赖,
 * 在 EmakiChat 启用后调用 {@link #available()} 判定能力可用性, 再取用具体服务</p>
 *
 * <p><strong>调用示例:</strong></p>
 * <pre>{@code
 * if (!EmakiChatApi.available()) {
 *     getLogger().warning("EmakiChat 未安装或未就绪, 本插件聊天集成不可用");
 *     return;
 * }
 * Result<ChatSessionView> view = EmakiChatApi.sessions().session("global");
 * Subscription sub = EmakiChatApi.events().subscribe("global", this::onChatEvent);
 * }</pre>
 */
public final class EmakiChatApi {

    private static volatile EmakiChatApiBridge bridge;

    private EmakiChatApi() {
    }

    /**
     * 安装运行时服务桥 (仅 EmakiChat 插件调用; 重复安装以最后一次为准)
     *
     * @param newBridge 服务桥实现; {@code null} 表示卸载 (插件停用)
     */
    public static void install(EmakiChatApiBridge newBridge) {
        bridge = newBridge;
    }

    /**
     * 卸载当前运行时服务桥, 仅当它仍是调用方持有的实例时生效
     *
     * @param expectedBridge 期望卸载的服务桥
     */
    public static void uninstall(EmakiChatApiBridge expectedBridge) {
        if (expectedBridge != null && bridge == expectedBridge) {
            bridge = null;
        }
    }

    /** {@return EmakiChat 运行时是否已就绪} */
    public static boolean available() {
        return bridge != null;
    }

    /**
     * 会话状态查询与资源释放
     *
     * @return 会话服务
     * @throws IllegalStateException EmakiChat 未就绪 (先判 {@link #available()})
     */
    public static ChatSessionService sessions() {
        return requireBridge().sessions();
    }

    /**
     * 会话消息队列管理
     *
     * @return 消息队列服务
     * @throws IllegalStateException EmakiChat 未就绪 (先判 {@link #available()})
     */
    public static MessageQueueService messages() {
        return requireBridge().messages();
    }

    /**
     * 会话事件订阅与取消
     *
     * @return 事件总线
     * @throws IllegalStateException EmakiChat 未就绪 (先判 {@link #available()})
     */
    public static ChatEventBus events() {
        return requireBridge().events();
    }

    /** {@return owner-scoped dynamic chat tag registration and rendering} */
    public static ChatTagService tags() {
        return requireBridge().tags();
    }

    private static EmakiChatApiBridge requireBridge() {
        EmakiChatApiBridge current = bridge;
        if (current == null) {
            throw new IllegalStateException("EmakiChat 未就绪: 请先调用 EmakiChatApi.available() 判定");
        }
        return current;
    }
}
