package emaki.jiuwu.craft.chat.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;

/**
 * EmakiChat 配置模型 (M0: channels/routing; M2: mute/filter/notify/audit)。
 *
 * <p>解析采用「宽松回退 + 全量收集问题」策略: 单个字段非法时回退默认值并把问题记入
 * {@link #issues}, 不抛出异常、不中断启动。调用方应一次性读出并打印 {@code issues} 中的
 * 全部问题, 而不是只报首个, 以便管理员一次修完。</p>
 */
public record AppConfig(
        String language,
        Map<String, ChannelDefinition> channels,
        RoutingSection routing,
        MuteSection mute,
        FilterSection filter,
        NotifySection notifySection,
        MsgSection msgSection,
        AuditSection audit,
        List<String> issues) {

    /** 频道范围类型的合法取值。 */
    private static final Set<String> SCOPE_TYPES = Set.of("global", "world", "radius", "permission", "team");

    /** 默认消息格式模板。 */
    private static final String DEFAULT_FORMAT = "<white>%player%</white>: %message%";

    public AppConfig {
        language = language == null || language.isBlank() ? "zh_CN" : language;
        channels = channels == null ? Map.of() : Map.copyOf(channels);
        routing = routing == null ? new RoutingSection(Map.of(), 256) : routing;
        mute = mute == null ? MuteSection.defaults() : mute;
        filter = filter == null ? FilterSection.defaults() : filter;
        notifySection = notifySection == null ? NotifySection.defaults() : notifySection;
        msgSection = msgSection == null ? MsgSection.defaults() : msgSection;
        audit = audit == null ? AuditSection.defaults() : audit;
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

    /** 禁言域: 时长上限、默认时长与到期扫描间隔 (FR-13/FR-14)。 */
    public record MuteSection(long maxDurationSeconds, long defaultDurationSeconds, int expireScanSeconds) {

        public static MuteSection defaults() {
            return new MuteSection(365L * 24 * 3600, 10 * 60, 30);
        }
    }

    /** 过滤域: 词表路径、归一化开关、白名单与分级禁言时长映射 (FR-18 至 FR-22)。 */
    public record FilterSection(String wordlistPath, boolean normalize, List<String> whitelist,
            Map<String, String> muteDurations) {

        public FilterSection {
            wordlistPath = wordlistPath == null || wordlistPath.isBlank() ? "filter/filters.yml" : wordlistPath;
            whitelist = whitelist == null ? List.of() : List.copyOf(whitelist);
            muteDurations = muteDurations == null ? Map.of() : Map.copyOf(muteDurations);
        }

        public static FilterSection defaults() {
            return new FilterSection("filter/filters.yml", true, List.of(),
                    Map.of("low", "10m", "mid", "1h", "high", "1d"));
        }
    }

    /** 通知域: 被提及通知与处置通知开关 (FR-24/FR-25)。 */
    public record NotifySection(boolean mention, boolean moderation) {

        public static NotifySection defaults() {
            return new NotifySection(true, true);
        }
    }

    /** 私聊域: 双方与窥视格式模板、原版派发拦截开关 (FR-33/FR-34/FR-39)。 */
    public record MsgSection(String formatTo, String formatFrom, String formatSocialspy, boolean interceptVanilla) {

        public MsgSection {
            formatTo = formatTo == null || formatTo.isBlank()
                    ? "<gray>[<white>你</white> -> <white>%to%</white>] %message%</gray>" : formatTo;
            formatFrom = formatFrom == null || formatFrom.isBlank()
                    ? "<gray>[<white>%from%</white> -> <white>你</white>] %message%</gray>" : formatFrom;
            formatSocialspy = formatSocialspy == null || formatSocialspy.isBlank()
                    ? "<gray>[窥视] %from% -> %to%: %message%</gray>" : formatSocialspy;
        }

        public static MsgSection defaults() {
            return new MsgSection(null, null, null, true);
        }
    }

    /** 审计域: 断盘缓冲容量、刷盘节奏与四层留存天数 (FR-27; 留存清理属 M4)。 */
    public record AuditSection(int bufferCapacity, int flushIntervalMs, int batchSize,
            Map<String, Integer> retention) {

        public AuditSection {
            retention = retention == null ? Map.of() : Map.copyOf(retention);
        }

        public static AuditSection defaults() {
            return new AuditSection(8192, 1000, 256,
                    Map.of("l1", 365, "l2", 365, "l3", 180, "l4", 30));
        }
    }

    /** 构造一份可直接使用的默认配置 (global 与 local 各一, 空前缀表, 长度上限 256, M2 四域默认)。 */
    public static AppConfig defaults() {
        Map<String, ChannelDefinition> channels = new LinkedHashMap<>();
        channels.put("global", new ChannelDefinition("global", "全局", "global", "",
                "<gray>[<white>全局</white>] <white>%player%</white>: %message%", 0, "", true, false, true));
        channels.put("local", new ChannelDefinition("local", "本地", "radius", "50",
                "<gray>[<white>本地</white>] <white>%player%</white>: %message%", 0, "", false, false, true));
        return new AppConfig("zh_CN", channels, new RoutingSection(Map.of(), 256),
                MuteSection.defaults(), FilterSection.defaults(), NotifySection.defaults(),
                MsgSection.defaults(), AuditSection.defaults(), List.of());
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
        MuteSection mute = parseMute(section, defaults.mute(), issues);
        FilterSection filter = parseFilter(section, defaults.filter(), issues);
        NotifySection notify = parseNotify(section, defaults.notifySection(), issues);
        MsgSection msg = parseMsg(section, defaults.msgSection(), issues);
        AuditSection audit = parseAudit(section, defaults.audit(), issues);
        return new AppConfig(language, channels, routing, mute, filter, notify, msg, audit, issues);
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

    private static MuteSection parseMute(YamlSection section, MuteSection defaults, List<String> issues) {
        long maxDuration = parseDurationField(section, "mute.max_duration", defaults.maxDurationSeconds(), issues);
        long defaultDuration = parseDurationField(section, "mute.default_duration", defaults.defaultDurationSeconds(), issues);
        Integer scan = section.getInt("mute.expire_scan_seconds", defaults.expireScanSeconds());
        if (scan == null || scan <= 0) {
            issues.add("mute.expire_scan_seconds: 到期扫描间隔必须为正整数, 当前 " + scan
                    + ", 已回退默认 " + defaults.expireScanSeconds());
            scan = defaults.expireScanSeconds();
        }
        return new MuteSection(maxDuration, defaultDuration, scan);
    }

    private static FilterSection parseFilter(YamlSection section, FilterSection defaults, List<String> issues) {
        String wordlist = section.getString("filter.wordlist", defaults.wordlistPath());
        if (wordlist == null || wordlist.isBlank()) {
            issues.add("filter.wordlist: 词表路径不能为空, 已回退默认 " + defaults.wordlistPath());
            wordlist = defaults.wordlistPath();
        }
        boolean normalize = !Boolean.FALSE.equals(section.getBoolean("filter.normalize", true));
        List<String> whitelist = new ArrayList<>();
        YamlSection whitelistSection = section.getSection("filter.whitelist");
        if (whitelistSection != null) {
            for (String key : whitelistSection.getKeys(false)) {
                String value = whitelistSection.getString(key, null);
                if (value != null && !value.isBlank()) {
                    whitelist.add(value);
                }
            }
        }
        Map<String, String> muteDurations = new LinkedHashMap<>(defaults.muteDurations());
        YamlSection durationsSection = section.getSection("filter.mute_durations");
        if (durationsSection != null) {
            for (String severity : List.of("low", "mid", "high")) {
                String value = durationsSection.getString(severity, null);
                if (value == null) {
                    continue;
                }
                if (DurationParser.parseSeconds(value).isEmpty()) {
                    issues.add("filter.mute_durations." + severity + ": 非法时长 '" + value
                            + "', 已回退默认 " + defaults.muteDurations().get(severity));
                    continue;
                }
                muteDurations.put(severity, value);
            }
        }
        return new FilterSection(wordlist, normalize, whitelist, muteDurations);
    }

    private static NotifySection parseNotify(YamlSection section, NotifySection defaults, List<String> issues) {
        boolean mention = !Boolean.FALSE.equals(section.getBoolean("notify.mention", defaults.mention()));
        boolean moderation = !Boolean.FALSE.equals(section.getBoolean("notify.moderation", defaults.moderation()));
        return new NotifySection(mention, moderation);
    }

    private static MsgSection parseMsg(YamlSection section, MsgSection defaults, List<String> issues) {
        String formatTo = section.getString("msg.format_to", defaults.formatTo());
        String formatFrom = section.getString("msg.format_from", defaults.formatFrom());
        String formatSpy = section.getString("msg.format_socialspy", defaults.formatSocialspy());
        boolean intercept = !Boolean.FALSE.equals(section.getBoolean("msg.intercept_vanilla", defaults.interceptVanilla()));
        return new MsgSection(formatTo, formatFrom, formatSpy, intercept);
    }

    private static AuditSection parseAudit(YamlSection section, AuditSection defaults, List<String> issues) {
        Integer capacity = section.getInt("audit.buffer_capacity", defaults.bufferCapacity());
        if (capacity == null || capacity <= 0) {
            issues.add("audit.buffer_capacity: 断盘缓冲容量必须为正整数, 当前 " + capacity
                    + ", 已回退默认 " + defaults.bufferCapacity());
            capacity = defaults.bufferCapacity();
        }
        Integer flush = section.getInt("audit.flush_interval_ms", defaults.flushIntervalMs());
        if (flush == null || flush <= 0) {
            issues.add("audit.flush_interval_ms: 刷盘间隔必须为正整数, 当前 " + flush
                    + ", 已回退默认 " + defaults.flushIntervalMs());
            flush = defaults.flushIntervalMs();
        }
        Integer batch = section.getInt("audit.batch_size", defaults.batchSize());
        if (batch == null || batch <= 0) {
            issues.add("audit.batch_size: 批量大小必须为正整数, 当前 " + batch
                    + ", 已回退默认 " + defaults.batchSize());
            batch = defaults.batchSize();
        }
        Map<String, Integer> retention = new LinkedHashMap<>(defaults.retention());
        YamlSection retentionSection = section.getSection("audit.retention");
        if (retentionSection != null) {
            for (String layer : List.of("l1", "l2", "l3", "l4")) {
                Integer days = retentionSection.getInt(layer, null);
                if (days == null) {
                    continue;
                }
                if (days <= 0) {
                    issues.add("audit.retention." + layer + ": 留存天数必须为正整数, 当前 " + days
                            + ", 已回退默认 " + defaults.retention().get(layer));
                    continue;
                }
                retention.put(layer, days);
            }
        }
        return new AuditSection(capacity, flush, batch, retention);
    }

    private static long parseDurationField(YamlSection section, String path, long fallback, List<String> issues) {
        String value = section.getString(path, null);
        if (value == null || value.isBlank()) {
            return fallback;
        }
        Long parsed = DurationParser.parseSeconds(value).orElse(null);
        if (parsed == null) {
            issues.add(path + ": 非法时长 '" + value + "', 已回退默认 " + fallback + " 秒");
            return fallback;
        }
        return parsed;
    }

    /**
     * 校验审计四层留存天数区间 (3.6 / M4-A4): 越界直接拒启并指出层名, 不做部分修正。
     *
     * <p>区间: L1/L2 管理与审核 180 至 730 天, L3 私聊 180 至 365 天, L4 公屏原文 7 至 90 天。
     * 下界依据网络安全法第二十一条 (网络日志留存不少于六个月)。</p>
     *
     * @return 越界问题列表; 空表示全部合规
     */
    public List<String> retentionViolations() {
        List<String> violations = new ArrayList<>();
        checkRetention(violations, "l1", audit.retention().get("l1"), 180, 730);
        checkRetention(violations, "l2", audit.retention().get("l2"), 180, 730);
        checkRetention(violations, "l3", audit.retention().get("l3"), 180, 365);
        checkRetention(violations, "l4", audit.retention().get("l4"), 7, 90);
        return violations;
    }

    private static void checkRetention(List<String> violations, String layer, Integer days, int min, int max) {
        if (days == null) {
            violations.add("audit.retention." + layer + ": 留存天数缺失 (允许区间 " + min + " 至 " + max + ")");
            return;
        }
        if (days < min || days > max) {
            violations.add("audit.retention." + layer + ": 留存 " + days + " 天越界 (允许区间 "
                    + min + " 至 " + max + ", 层名 " + layer + ")");
        }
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
