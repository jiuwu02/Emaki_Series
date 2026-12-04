package emaki.jiuwu.craft.chat.filter;

import java.util.Locale;
import java.util.Set;

/**
 * 一条违禁词条 (FR-18 至 FR-22)。
 *
 * @param id       词条标识 (与 term 一致, 运维可读)
 * @param term     词条文本; {@code regex} 为 {@code false} 时参与归一化包含匹配,
 *                为 {@code true} 时按原样编译正则对原文匹配 (3.4 步 4)
 * @param action   处置动作: {@code log} 仅记录 / {@code warn} 拦截并警告 /
 *                {@code block} 拦截 / {@code mute} 拦截并自动禁言
 * @param severity 处置级别: {@code low} / {@code mid} / {@code high} (FR-20 三档,
 *                多条命中只执行最高档的一次处置)
 * @param scopes   作用域: {@code global} / {@code channel:<id>} / {@code private} (FR-22)
 * @param regex    是否正则条目
 */
public record FilterEntry(String id, String term, String action, String severity,
        Set<String> scopes, boolean regex) {

    /** 合法处置动作。 */
    public static final Set<String> ACTIONS = Set.of("log", "warn", "block", "mute");
    /** 合法处置级别。 */
    public static final Set<String> SEVERITIES = Set.of("low", "mid", "high");

    public FilterEntry {
        term = term == null ? "" : term;
        action = action == null ? "block" : action.toLowerCase(Locale.ROOT);
        severity = severity == null ? "mid" : severity.toLowerCase(Locale.ROOT);
        scopes = scopes == null || scopes.isEmpty() ? Set.of("global") : Set.copyOf(scopes);
    }

    /** {@return 级别权重: low=1, mid=2, high=3; 非法级别按 mid 计} */
    public int severityRank() {
        return switch (severity) {
            case "low" -> 1;
            case "high" -> 3;
            default -> 2;
        };
    }

    /**
     * 判定本词条的作用域是否覆盖给定场景。
     *
     * @param channelId 目标频道 id, 私聊场景为 {@code null}
     */
    public boolean appliesTo(String channelId) {
        if (scopes.contains("global")) {
            return true;
        }
        if (channelId == null) {
            return scopes.contains("private");
        }
        return scopes.contains("channel:" + channelId);
    }
}
