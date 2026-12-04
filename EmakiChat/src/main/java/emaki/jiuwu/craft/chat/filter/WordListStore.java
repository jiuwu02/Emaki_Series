package emaki.jiuwu.craft.chat.filter;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;

/**
 * 违禁词表仓储: {@code filter/filters.yml} 加载校验与增删落盘 (FR-18)。
 *
 * <p>加载期全错误校验: 非法处置动作、非法级别、非法正则逐条收集问题并跳过该词条,
 * 不中断加载。{@code filter add / remove} 的改动写回词表文件 (重启不丢);
 * {@code filter reload} 重新加载即热更新的 M2 简单形态 (FR-23 的无中间态语义随 M4 完善)。</p>
 */
public final class WordListStore {

    private final File storageFile;

    public WordListStore(File dataFolder, String relativePath) {
        this.storageFile = new File(dataFolder, relativePath);
    }

    /** 词表文件路径。 */
    public File file() {
        return storageFile;
    }

    /**
     * 加载词表并逐条校验。
     *
     * @return 加载结果; {@link LoadResult#issues()} 为全部校验问题 (可能为空)
     */
    public LoadResult load() {
        List<String> issues = new ArrayList<>();
        Map<String, FilterEntry> entries = new LinkedHashMap<>();
        if (storageFile.isFile()) {
            YamlSection root = YamlFiles.load(storageFile);
            YamlSection terms = root.getSection("terms");
            if (terms != null) {
                for (String term : terms.getKeys(false)) {
                    YamlSection entry = terms.getSection(term);
                    if (entry == null) {
                        issues.add("terms." + term + ": 不是有效的词条节点, 已跳过");
                        continue;
                    }
                    FilterEntry parsed = parseEntry(term, entry, issues);
                    if (parsed != null) {
                        entries.put(term, parsed);
                    }
                }
            }
        }
        this.snapshot = Map.copyOf(entries);
        return new LoadResult(entries, issues);
    }

    private static FilterEntry parseEntry(String term, YamlSection entry, List<String> issues) {
        if (term.isBlank()) {
            issues.add("terms: 存在空白词条, 已跳过");
            return null;
        }
        String action = entry.getString("action", "block");
        action = action == null ? "block" : action.trim().toLowerCase(java.util.Locale.ROOT);
        if (!FilterEntry.ACTIONS.contains(action)) {
            issues.add("terms." + term + ".action: 非法处置动作 '" + action + "', 仅支持 " + FilterEntry.ACTIONS);
            return null;
        }
        String severity = entry.getString("severity", "mid");
        severity = severity == null ? "mid" : severity.trim().toLowerCase(java.util.Locale.ROOT);
        if (!FilterEntry.SEVERITIES.contains(severity)) {
            issues.add("terms." + term + ".severity: 非法处置级别 '" + severity + "', 仅支持 " + FilterEntry.SEVERITIES);
            return null;
        }
        boolean regex = Boolean.TRUE.equals(entry.getBoolean("regex", false));
        if (regex) {
            try {
                Pattern.compile(term);
            } catch (PatternSyntaxException exception) {
                issues.add("terms." + term + ": 正则编译失败 (" + exception.getDescription() + "), 已跳过");
                return null;
            }
        }
        Set<String> scopes = new LinkedHashSet<>();
        List<String> rawScopes = entry.getStringList("scopes");
        if (rawScopes == null || rawScopes.isEmpty()) {
            scopes.add("global");
        } else {
            for (String scope : rawScopes) {
                if (scope != null && !scope.isBlank()) {
                    scopes.add(scope.trim());
                }
            }
        }
        return new FilterEntry(term, term, action, severity, scopes, regex);
    }

    /** 新增或覆盖词条并写回词表文件。 */
    public Optional<String> add(FilterEntry entry) {
        Map<String, FilterEntry> next = new LinkedHashMap<>(current());
        next.put(entry.term(), entry);
        return write(next);
    }

    /** 删除词条并写回词表文件; 词条不存在返回错误描述。 */
    public Optional<String> remove(String term) {
        Map<String, FilterEntry> next = new LinkedHashMap<>(current());
        if (!next.containsKey(term)) {
            return Optional.of("词条不存在: " + term);
        }
        next.remove(term);
        return write(next);
    }

    /** {@return 上次 {@link #load} 或写回后的词条快照} */
    public Map<String, FilterEntry> current() {
        return snapshot;
    }

    private volatile Map<String, FilterEntry> snapshot = Map.of();

    /** 写回后刷新快照 (add/remove 之后 filter reload 不回退改动)。 */
    private Optional<String> write(Map<String, FilterEntry> next) {
        Map<String, Object> termsYaml = new LinkedHashMap<>();
        for (FilterEntry entry : next.values()) {
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("action", entry.action());
            node.put("severity", entry.severity());
            node.put("scopes", new ArrayList<>(entry.scopes()));
            node.put("regex", entry.regex());
            termsYaml.put(entry.term(), node);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("terms", termsYaml);
        try {
            YamlFiles.save(storageFile, root);
            this.snapshot = Map.copyOf(next);
            return Optional.empty();
        } catch (Exception exception) {
            return Optional.of("写入词表失败: " + exception.getMessage());
        }
    }

    /** 词表加载结果: 词条表与全部校验问题。 */
    public record LoadResult(Map<String, FilterEntry> entries, List<String> issues) {

        public LoadResult {
            entries = entries == null ? Map.of() : Map.copyOf(entries);
            issues = issues == null ? List.of() : List.copyOf(issues);
        }
    }
}
