package emaki.jiuwu.craft.chat.channel;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import emaki.jiuwu.craft.chat.config.AppConfig.ChannelDefinition;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;

/**
 * 频道注册表：写时复制不可变快照 + channels.yml 运行时持久化。
 *
 * <p>任何线程可无锁读取 {@link #snapshot()}（整体替换引用）；增删改/启停产生新快照并落盘到
 * {@code channels.yml}（config.yml 仅作首启种子，注释永不回写）。加载期对频道定义做全错误校验，
 * 命中定义错误即拒启（FR-01）。守卫：不可停用最后一个可用频道、不可删除默认频道。</p>
 */
public final class ChannelRegistry {

    private static final Set<String> SCOPE_TYPES = Set.of("global", "world", "radius", "permission", "team");

    private final File storageFile;
    private final Map<String, ChannelDefinition> seed;
    private volatile Map<String, ChannelDefinition> channels = Map.of();

    public ChannelRegistry(File dataFolder, Map<String, ChannelDefinition> seed) {
        this.storageFile = new File(dataFolder, "channels.yml");
        this.seed = new LinkedHashMap<>(seed);
    }

    /** 当前频道快照（不可变）。 */
    public Map<String, ChannelDefinition> snapshot() {
        return channels;
    }

    public Optional<ChannelDefinition> byId(String id) {
        return Optional.ofNullable(channels.get(id));
    }

    /**
     * 加载频道：channels.yml 存在则以其为准，否则用 config 种子并落盘。
     *
     * @return 校验问题列表；非空表示存在频道定义错误（调用方据此拒启，FR-01）
     */
    public synchronized List<String> load() {
        Map<String, ChannelDefinition> loaded = read();
        if (loaded.isEmpty()) {
            loaded = new LinkedHashMap<>(seed);
            this.channels = Map.copyOf(loaded);
            write(loaded);
            return List.of();
        }
        List<String> issues = validate(loaded);
        this.channels = Map.copyOf(loaded);
        return issues;
    }

    /** 新建频道（FR-03）。返回错误信息，空表示成功。 */
    public synchronized Optional<String> create(ChannelDefinition definition) {
        if (channels.containsKey(definition.id())) {
            return Optional.of("频道已存在: " + definition.id());
        }
        Map<String, ChannelDefinition> next = new LinkedHashMap<>(channels);
        next.put(definition.id(), definition);
        List<String> issues = validate(next);
        return issues.isEmpty() ? commit(next) : Optional.of(issues.get(0));
    }

    /** 整体替换频道定义（FR-04 原子替换）。 */
    public synchronized Optional<String> update(ChannelDefinition definition) {
        if (!channels.containsKey(definition.id())) {
            return Optional.of("频道不存在: " + definition.id());
        }
        Map<String, ChannelDefinition> next = new LinkedHashMap<>(channels);
        next.put(definition.id(), definition);
        List<String> issues = validate(next);
        return issues.isEmpty() ? commit(next) : Optional.of(issues.get(0));
    }

    /** 删除频道（FR-05）；默认频道拒绝删除。 */
    public synchronized Optional<String> delete(String id) {
        ChannelDefinition existing = channels.get(id);
        if (existing == null) {
            return Optional.of("频道不存在: " + id);
        }
        if (existing.isDefault()) {
            return Optional.of("默认频道不可删除: " + id);
        }
        Map<String, ChannelDefinition> next = new LinkedHashMap<>(channels);
        next.remove(id);
        return commit(next);
    }

    /** 启用/停用频道（FR-02）；停用最后一个可用频道拒绝。 */
    public synchronized Optional<String> setEnabled(String id, boolean enabled) {
        ChannelDefinition existing = channels.get(id);
        if (existing == null) {
            return Optional.of("频道不存在: " + id);
        }
        if (!enabled && existing.enabled() && countEnabled() <= 1) {
            return Optional.of("不可停用最后一个可用频道: " + id);
        }
        Map<String, ChannelDefinition> next = new LinkedHashMap<>(channels);
        next.put(id, existing.withEnabled(enabled));
        return commit(next);
    }

    /** 修改单字段（FR-04）。字段值校验失败返回错误。 */
    public synchronized Optional<String> setField(String id, String field, String value) {
        ChannelDefinition existing = channels.get(id);
        if (existing == null) {
            return Optional.of("频道不存在: " + id);
        }
        ChannelDefinition updated = existing.with(field, value);
        if (updated == existing) {
            return Optional.of("未知字段: " + field);
        }
        Map<String, ChannelDefinition> next = new LinkedHashMap<>(channels);
        next.put(id, updated);
        List<String> issues = validate(next);
        return issues.isEmpty() ? commit(next) : Optional.of(issues.get(0));
    }

    private Optional<String> commit(Map<String, ChannelDefinition> next) {
        this.channels = Map.copyOf(next);
        write(next);
        return Optional.empty();
    }

    private int countEnabled() {
        int count = 0;
        for (ChannelDefinition definition : channels.values()) {
            if (definition.enabled()) {
                count++;
            }
        }
        return count;
    }

    /** 全错误校验（FR-01/FR-30）：一次列出全部问题。 */
    public static List<String> validate(Map<String, ChannelDefinition> definitions) {
        List<String> issues = new ArrayList<>();
        int defaults = 0;
        for (Map.Entry<String, ChannelDefinition> entry : definitions.entrySet()) {
            String id = entry.getKey();
            ChannelDefinition definition = entry.getValue();
            String scopeType = definition.scopeType() == null ? "" : definition.scopeType().trim().toLowerCase(Locale.ROOT);
            if (!SCOPE_TYPES.contains(scopeType)) {
                issues.add("channels." + id + ".scope_type: 非法范围类型 '" + scopeType + "', 仅支持 " + SCOPE_TYPES);
            }
            if ("radius".equals(scopeType) && !isPositiveNumber(definition.scopeValue())) {
                issues.add("channels." + id + ".scope_value: 半径频道必须为正数, 当前 '" + definition.scopeValue() + "'");
            }
            if (definition.cooldown() < 0) {
                issues.add("channels." + id + ".cooldown: 冷却秒数必须为非负整数");
            }
            if (definition.isDefault()) {
                defaults++;
            }
        }
        if (defaults != 1) {
            issues.add("channels: 默认频道数量必须恰好为 1, 当前为 " + defaults);
        }
        return issues;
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

    // ---- channels.yml 读写 ----

    private Map<String, ChannelDefinition> read() {
        if (!storageFile.isFile()) {
            return Map.of();
        }
        YamlSection root = YamlFiles.load(storageFile);
        YamlSection channelsSection = root.getSection("channels");
        if (channelsSection == null) {
            return Map.of();
        }
        Map<String, ChannelDefinition> result = new LinkedHashMap<>();
        for (String id : channelsSection.getKeys(false)) {
            YamlSection entry = channelsSection.getSection(id);
            if (entry == null) {
                continue;
            }
            result.put(id, new ChannelDefinition(id,
                    entry.getString("display", id),
                    entry.getString("scope_type", "global"),
                    entry.getString("scope_value", ""),
                    entry.getString("format", "<white>%player%</white>: %message%"),
                    entry.getInt("cooldown", 0),
                    entry.getString("permission", ""),
                    Boolean.TRUE.equals(entry.getBoolean("default", false)),
                    Boolean.TRUE.equals(entry.getBoolean("forced", false)),
                    !Boolean.FALSE.equals(entry.getBoolean("enabled", true))));
        }
        return result;
    }

    private void write(Map<String, ChannelDefinition> definitions) {
        Map<String, Object> channelsYaml = new LinkedHashMap<>();
        for (Map.Entry<String, ChannelDefinition> entry : definitions.entrySet()) {
            ChannelDefinition definition = entry.getValue();
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("display", definition.display());
            node.put("scope_type", definition.scopeType());
            node.put("scope_value", definition.scopeValue());
            node.put("format", definition.format());
            node.put("cooldown", definition.cooldown());
            node.put("permission", definition.permission());
            node.put("default", definition.isDefault());
            node.put("forced", definition.isForced());
            node.put("enabled", definition.enabled());
            channelsYaml.put(entry.getKey(), node);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("channels", channelsYaml);
        try {
            YamlFiles.save(storageFile, root);
        } catch (Exception exception) {
            throw new IllegalStateException("写入频道定义失败: " + storageFile, exception);
        }
    }
}
