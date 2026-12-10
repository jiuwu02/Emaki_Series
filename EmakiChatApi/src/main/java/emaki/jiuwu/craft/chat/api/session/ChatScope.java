package emaki.jiuwu.craft.chat.api.session;

import java.util.Locale;

/**
 * 动态会话的接收者范围声明
 *
 * <p>动态会话由外部插件经 {@link ChatSessionService#register} 创建, 接收者由显式成员名单决定,
 * 不复用 {@code channels.yml} 的 {@code scope_type} 四类静态范围 —— 静态范围是服主配置,
 * 动态会话是运行期资源, 两者语义不同</p>
 *
 * <p>当前只有 {@link #MEMBERS} 一种类型; 成员经
 * {@link ChatSessionService#addMembers} 与 {@link ChatSessionService#removeMembers} 维护</p>
 *
 * @param type  范围类型, 当前固定为 {@link #MEMBERS}
 * @param value 范围参数; {@link #MEMBERS} 下留空
 */
public record ChatScope(String type, String value) {

    /** 显式成员名单: 接收者恰为已登记的成员 */
    public static final String MEMBERS = "members";

    public ChatScope {
        type = type == null || type.isBlank() ? MEMBERS : type.trim().toLowerCase(Locale.ROOT);
        value = value == null ? "" : value;
    }

    /** {@return 接收者为显式成员名单的范围} */
    public static ChatScope members() {
        return new ChatScope(MEMBERS, "");
    }

    /** {@return 是否为成员名单范围} */
    public boolean isMembers() {
        return MEMBERS.equals(type);
    }
}
