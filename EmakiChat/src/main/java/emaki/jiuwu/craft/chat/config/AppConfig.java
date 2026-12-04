package emaki.jiuwu.craft.chat.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;

/**
 * EmakiChat 配置模型 (M0 骨架: 仅 channels 与 routing 两域)。
 *
 * <p>解析采用「宽松回退 + 全量收集问题」策略: 单个字段非法时回退默认值并把问题记入
 * {@link #issues}, 不抛出异常、不中断启动。调用方应一次性读出并打印 {@code issues} 中的
 * 全部问题, 而不是只报首个, 以便管理员一次修完。</p>
 */
public record AppConfig(
        String language,
        Map<String, ChannelDefinition> channels,
        RoutingSection routing,
        List<String> issues) {

    /** 频道范围类型的合法取值。 */
    private static final Set<String> SCOPE_TYPES = Set.of("global", "world", "radius", "permission", "team");

    /** 默认消息格式模板。 */
    private static final String DEFAULT_FORMAT = "<white>%player%</white>: %message%";

    public AppConfig {
        language = language == null || language.isBlank() ? "zh_CN" : language;
        channels = channels == null ? Map.of() : Map.copyOf(channels);
        routing = routing == null ? new RoutingSection(Map.of(), 256) : routing;
        issues = issues == null ? List.of() : List.copyOf(issues);
    }

    /** 频道定义。 */
    public record ChannelDefinition(
            String id,
            String display,
            String scopeType,
            String scopeValue,
            String format,
            int cooldown,
            String permission,
            boolean isDefault,
            boolean isForced,
            boolean enabled) {

        /** 返回翻转启用状态后的新定义 (FR-02)。 */
        public ChannelDefinition withEnabled(boolean value) {
            return new ChannelDefinition(id, display, scopeType, scopeValue, format, cooldown, permission,
                    isDefault, isForced, value);
        }

        /** 按字段名单值替换 (FR-04 channel set); 未识别字段原样返回, 由调用方先做取值校验。 */
        public ChannelDefinition with(String field, String value) {
            return switch (field.toLowerCase(Locale.ROOT)) {
                case "display" -> new ChannelDefinition(id, value, scopeType, scopeValue, format, cooldown,
                        permission, isDefault, isForced, enabled);
                case "scope_type", "scopetype" -> new ChannelDefinition(id, display, value, scopeValue, format,
                        cooldown, permission, isDefault, isForced, enabled);
                case "scope_value", "scopevalue" -> new ChannelDefinition(id, display, scopeType, value, format,
                        cooldown, permission, isDefault, isForced, enabled);
                case "format" -> new ChannelDefinition(id, display, scopeType, scopeValue, value, cooldown,
                        permission, isDefault, isForced, enabled);
                case "cooldown" -> new ChannelDefinition(id, display, scopeType, scopeValue, format,
                        parseCooldown(value, cooldown), permission, isDefault, isForced, enabled);
                case "permission" -> new ChannelDefinition(id, display, scopeType, scopeValue, format, cooldown,
                        value, isDefault, isForced, enabled);
                case "default" -> new ChannelDefinition(id, display, scopeType, scopeValue, format, cooldown,
                        permission, Boolean.parseBoolean(value), isForced, enabled);
                case "forced" -> new ChannelDefinition(id, display, scopeType, scopeValue, format, cooldown,
                        permission, isDefault, Boolean.parseBoolean(value), enabled);
                case "enabled" -> new ChannelDefinition(id, display, scopeType, scopeValue, format, cooldown,
                        permission, isDefault, isForced, Boolean.parseBoolean(value));
                default -> this;
            };
        }

        private static int parseCooldown(String value, int fallback) {
            try {
                return Integer.parseInt(value.trim());
            } catch (NumberFormatException exception) {
                return fallback;
            }
        }
    }

    /** 消息路由域: 快捷前缀表与消息长度上限。 */
    public record RoutingSection(Map<String, String> prefixes, int maxLength) {

        public RoutingSection {
            prefixes = prefixes == null ? Map.of() : Map.copyOf(prefixes);
        }
    }

    /** 构造一份可直接使用的默认配置 (global 与 local 各一, 空前缀表, 长度上限 256)。 */
    public static AppConfig defaults() {
        Map<String, ChannelDefinition> channels = new LinkedHashMap<>();
        channels.put("global", new ChannelDefinition("global", "全局", "global", "",
                "<gray>[<white>全局</white>] <white>%player%</white>: %message%", 0, "", true, false, true));
        channels.put("local", new ChannelDefinition("local", "本地", "radius", "50",
                "<gray>[<white>本地</white>] <white>%player%</white>: %message%", 0, "", false, false, true));
        return new AppConfig("zh_CN", channels, new RoutingSection(Map.of(), 256), List.of());
    }

    /**
     * 宽松解析配置并收集全部问题。
     *
     * @param section 配置根节点; 为空时返回默认配置
     * @return 解析结果; {@link #issues} 列出全部校验问题 (可能为空), 非法字段已回退默认值
     */
    public static AppConfig parse(YamlSection section) {
        AppConfig defaults = defaults();
        if (section == null || section.isEmpty()) {
            return defaults;
        }
        List<String> issues = new ArrayList<>();
        String language = section.getString("language", defaults.language());
        Map<String, ChannelDefinition> channels = parseChannels(section, issues);
        RoutingSection routing = parseRouting(section, defaults.routing(), issues);
        return new AppConfig(language, channels, routing, issues);
    }

    private static Map<String, ChannelDefinition> parseChannels(YamlSection section, List<String> issues) {
        Map<String, ChannelDefinition> fallback = defaults().channels();
        YamlSection channelsSection = section.getSection("channels");
        if (channelsSection == null || channelsSection.isEmpty()) {
            issues.add("channels: 未定义任何频道, 已回退默认频道 (global, local)");
            return fallback;
        }
        Map<String, ChannelDefinition> channels = new LinkedHashMap<>();
        int defaultCount = 0;
        for (String id : channelsSection.getKeys(false)) {
            YamlSection entry = channelsSection.getSection(id);
            if (entry == null) {
                issues.add("channels." + id + ": 不是有效的频道节点, 已跳过");
                continue;
            }
            String scopeType = entry.getString("scope_type", "global").trim().toLowerCase(Locale.ROOT);
            if (!SCOPE_TYPES.contains(scopeType)) {
                issues.add("channels." + id + ".scope_type: 非法范围类型 '" + scopeType + "', 仅支持 " + SCOPE_TYPES);
            }
            String scopeValue = entry.getString("scope_value", "");
            if ("radius".equals(scopeType) && !isPositiveNumber(scopeValue)) {
                issues.add("channels." + id + ".scope_value: 半径频道必须为正数, 当前 '" + scopeValue + "'");
            }
            Integer cooldown = entry.getInt("cooldown", 0);
            if (cooldown == null || cooldown < 0) {
                issues.add("channels." + id + ".cooldown: 冷却秒数必须为非负整数");
                cooldown = 0;
            }
            boolean isDefault = Boolean.TRUE.equals(entry.getBoolean("default", false));
            boolean isForced = Boolean.TRUE.equals(entry.getBoolean("forced", false));
            boolean enabled = !Boolean.FALSE.equals(entry.getBoolean("enabled", true));
            if (isDefault) {
                defaultCount++;
            }
            channels.put(id, new ChannelDefinition(id,
                    entry.getString("display", id),
                    scopeType,
                    scopeValue,
                    entry.getString("format", DEFAULT_FORMAT),
                    cooldown,
                    entry.getString("permission", ""),
                    isDefault,
                    isForced,
                    enabled));
        }
        if (channels.isEmpty()) {
            issues.add("channels: 无任何有效频道, 已回退默认频道 (global, local)");
            return fallback;
        }
        if (defaultCount != 1) {
            issues.add("channels: 默认频道数量必须恰好为 1, 当前为 " + defaultCount);
        }
        return channels;
    }

    private static RoutingSection parseRouting(YamlSection section, RoutingSection defaults, List<String> issues) {
        Map<String, String> prefixes = new LinkedHashMap<>();
        YamlSection prefixesSection = section.getSection("routing.prefixes");
        if (prefixesSection != null) {
            for (String key : prefixesSection.getKeys(false)) {
                if (key == null || key.isBlank()) {
                    issues.add("routing.prefixes: 存在空白快捷前缀, 已跳过");
                    continue;
                }
                prefixes.put(key, prefixesSection.getString(key, ""));
            }
        }
        Integer maxLength = section.getInt("routing.max_length", defaults.maxLength());
        if (maxLength == null || maxLength <= 0) {
            issues.add("routing.max_length: 消息长度上限必须为正整数, 当前 " + maxLength + ", 已回退默认 " + defaults.maxLength());
            maxLength = defaults.maxLength();
        }
        return new RoutingSection(prefixes, maxLength);
    }

    private static boolean isPositiveNumber(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        try {
            return Double.parseDouble(value.trim()) > 0;
        } catch (NumberFormatException exception) {
            return false;
        }
    }
}
