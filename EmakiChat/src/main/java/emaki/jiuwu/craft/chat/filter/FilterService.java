package emaki.jiuwu.craft.chat.filter;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import org.bukkit.entity.Player;

import emaki.jiuwu.craft.chat.audit.AuditService;
import emaki.jiuwu.craft.chat.config.AppConfig;
import emaki.jiuwu.craft.chat.config.DurationParser;
import emaki.jiuwu.craft.chat.mute.MuteService;
import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.corelib.service.MessageService;

/**
 * 违禁词过滤流水线 (FR-18 至 FR-22, 3.4)。
 *
 * <p>流程: 白名单整句豁免 → 归一化 (可关) → 精确匹配 (Aho-Corasick 一次扫描) → 正则匹配
 * (编译缓存, 对原文) → 作用域过滤 → 处置合并 (多条命中只执行最高档的一次处置, UT-04) →
 * 执行处置动作并写 L2 审计。三档处置互不串档 (FR-20): 同档取动作强度最高者,
 * 跨档取级别最高档。豁免权限 {@code emakichat.bypass.filter} 由调用方先行判定。</p>
 */
public final class FilterService {

    /** 处置动作强度: 数值越大越重。 */
    private static final Map<String, Integer> ACTION_POWER = Map.of("log", 1, "warn", 2, "block", 3, "mute", 4);

    private final WordListStore store;
    private final TextNormalizer normalizer;
    private final MuteService muteService;
    private final AuditService audit;
    private final MessageService messages;
    private final Supplier<AppConfig> config;
    private final emaki.jiuwu.craft.chat.notify.AlertService alertService;
    private volatile Snapshot snapshot = Snapshot.empty();
    private volatile List<String> lastIssues = List.of();

    public FilterService(WordListStore store, TextNormalizer normalizer, MuteService muteService,
            AuditService audit, MessageService messages, Supplier<AppConfig> config,
            emaki.jiuwu.craft.chat.notify.AlertService alertService) {
        this.store = store;
        this.normalizer = normalizer;
        this.muteService = muteService;
        this.audit = audit;
        this.messages = messages;
        this.config = config;
        this.alertService = alertService;
    }

    /**
     * 加载词表并重建匹配快照 (写时复制, 聊天回调只读)。串行执行, 热更新期间消息
     * 一律用旧快照判定, 不丢消息且无中间态全放行 (FR-23)。
     *
     * @return 全部校验问题 (可能为空)
     */
    public synchronized List<String> reload() {
        WordListStore.LoadResult result = store.load();
        List<FilterEntry> entries = new ArrayList<>(result.entries().values());
        List<String> exactTerms = new ArrayList<>();
        List<FilterEntry> exactEntries = new ArrayList<>();
        List<RegexEntry> regexEntries = new ArrayList<>();
        for (FilterEntry entry : entries) {
            if (entry.regex()) {
                regexEntries.add(new RegexEntry(entry, Pattern.compile(entry.term())));
            } else {
                exactTerms.add(normalizer.normalize(entry.term()));
                exactEntries.add(entry);
            }
        }
        Set<String> whitelist = new LinkedHashSet<>();
        for (String term : config.get().filter().whitelist()) {
            String normalized = normalizer.normalize(term);
            if (!normalized.isEmpty()) {
                whitelist.add(normalized);
            }
        }
        this.snapshot = new Snapshot(AhoCorasick.build(exactTerms), exactEntries,
                List.copyOf(regexEntries), Set.copyOf(whitelist));
        this.lastIssues = result.issues();
        return result.issues();
    }

    /** {@return 上次 {@link #reload} 的校验问题} */
    public List<String> issues() {
        return lastIssues;
    }

    /** {@return 当前词条总数 (含正则条目)} */
    public int termCount() {
        return snapshot.exactEntries().size() + snapshot.regexEntries().size();
    }

    /** {@return 全部词条 (精确条目在前, 正则条目在后; 供 filter list 展示)} */
    public List<FilterEntry> listEntries() {
        Snapshot current = snapshot;
        List<FilterEntry> entries = new ArrayList<>(current.exactEntries());
        for (RegexEntry regex : current.regexEntries()) {
            entries.add(regex.entry());
        }
        return entries;
    }

    /**
     * 纯匹配判定 (不含处置执行, 探针与查询用)。
     *
     * @param channelId 目标频道 id, 私聊传 {@code null}
     * @param message   消息原文
     * @return 命中的词条 (按级别与动作强度降序) 与合并后的处置; 无命中时 {@code action} 为空串
     */
    public Outcome inspect(String channelId, String message) {
        Snapshot current = snapshot;
        if (message == null || message.isBlank()) {
            return Outcome.none();
        }
        String normalized = normalizer.normalize(message);
        if (!current.whitelist().isEmpty() && current.whitelist().contains(normalized)) {
            return Outcome.none();
        }
        Set<FilterEntry> hits = new LinkedHashSet<>();
        for (int index : current.automaton().match(normalized)) {
            hits.add(current.exactEntries().get(index));
        }
        for (RegexEntry regex : current.regexEntries()) {
            if (regex.pattern().matcher(message).find()) {
                hits.add(regex.entry());
            }
        }
        List<FilterEntry> applicable = new ArrayList<>();
        for (FilterEntry entry : hits) {
            if (entry.appliesTo(channelId)) {
                applicable.add(entry);
            }
        }
        if (applicable.isEmpty()) {
            return Outcome.none();
        }
        applicable.sort(Comparator.comparingInt(FilterEntry::severityRank).reversed()
                .thenComparing(entry -> -ACTION_POWER.getOrDefault(entry.action(), 0)));
        String severity = applicable.get(0).severity();
        String action = "log";
        for (FilterEntry entry : applicable) {
            if (!entry.severity().equals(severity)) {
                break;
            }
            if (ACTION_POWER.getOrDefault(entry.action(), 0) > ACTION_POWER.getOrDefault(action, 0)) {
                action = entry.action();
            }
        }
        return new Outcome(List.copyOf(applicable), action, severity);
    }

    /**
     * 执行过滤全流程: 匹配、处置合并、执行处置动作、写 L2 审计与通知。
     *
     * @param contentRef 调用方先行写入的 L4 正文记录序列号 (3.6: 被拦截消息 L4 记正文, L2 记事件)
     * @return 是否放行 ({@code true} 消息继续投递)
     */
    public boolean process(Player sender, String channelId, String message, long contentRef) {
        Outcome outcome = inspect(channelId, message);
        if (outcome.hits().isEmpty()) {
            return true;
        }
        FilterEntry top = outcome.hits().get(0);
        audit.logL2("filter." + outcome.action(), sender.getUniqueId().toString(),
                String.valueOf(channelId),
                top.term() + " | " + outcome.action() + " | " + outcome.severity()
                        + " | 命中 " + outcome.hits().size() + " 条",
                contentRef);
        notifyModerators(sender, top, outcome, channelId);
        // FR-26: 高危命中推送审核员告警 (保序队列)
        if ("high".equals(outcome.severity()) && alertService != null) {
            alertService.push(sender.getName() + " 命中高危词条 " + top.term()
                    + " | 处置 " + outcome.action() + " | 频道 " + (channelId == null ? "私聊" : channelId));
        }
        switch (outcome.action()) {
            case "log" -> { }
            case "warn" -> messages.send(sender, LogTag.CHAT, "filter.warned", Map.of());
            case "mute" -> {
                messages.send(sender, LogTag.CHAT, "filter.muted_notice", Map.of("duration",
                        autoMuteDuration(outcome.severity())));
                applyAutoMute(sender, outcome.severity());
            }
            default -> messages.send(sender, LogTag.CHAT, "filter.blocked", Map.of());
        }
        return "log".equals(outcome.action());
    }

    /** 新增词条 (命令用): 写回词表并重建快照。 */
    public Optional<String> add(FilterEntry entry) {
        Optional<String> error = store.add(entry);
        if (error.isEmpty()) {
            reload();
        }
        return error;
    }

    /** 删除词条 (命令用): 写回词表并重建快照。 */
    public Optional<String> remove(String term) {
        Optional<String> error = store.remove(term);
        if (error.isEmpty()) {
            reload();
        }
        return error;
    }

    private void applyAutoMute(Player sender, String severity) {
        long seconds = DurationParser.parseSeconds(autoMuteDuration(severity)).orElse(600L);
        muteService.mute(sender.getUniqueId(), sender.getName(), "global", "",
                seconds, "自动禁言: 违禁词命中 (" + severity + ")", null, "系统");
    }

    private String autoMuteDuration(String severity) {
        return config.get().filter().muteDurations().getOrDefault(severity, "10m");
    }

    private void notifyModerators(Player sender, FilterEntry top, Outcome outcome, String channelId) {
        if (!config.get().notifySection().moderation()) {
            return;
        }
        for (Player player : org.bukkit.Bukkit.getOnlinePlayers()) {
            if (player.hasPermission("emakichat.mod.notify")) {
                messages.send(player, LogTag.CHAT, "filter.notify_mod_action", Map.of(
                        "player", sender.getName(),
                        "term", top.term(),
                        "action", outcome.action(),
                        "channel", channelId == null ? "私聊" : channelId));
            }
        }
    }

    /** 匹配快照: 自动机与条目表整体替换, 任何线程无锁读 (3.8)。 */
    private record Snapshot(AhoCorasick automaton, List<FilterEntry> exactEntries,
            List<RegexEntry> regexEntries, Set<String> whitelist) {

        static Snapshot empty() {
            return new Snapshot(AhoCorasick.build(List.of()), List.of(), List.of(), Set.of());
        }
    }

    /** 正则条目: 编译结果缓存 (3.4 步 4)。 */
    private record RegexEntry(FilterEntry entry, Pattern pattern) {
    }

    /**
     * 过滤判定结果。
     *
     * @param hits     命中的词条, 按级别与动作强度降序
     * @param action   合并后的处置动作 ({@code log}/{@code warn}/{@code block}/{@code mute}), 无命中为空串
     * @param severity 合并后的处置级别 ({@code low}/{@code mid}/{@code high}), 无命中为空串
     */
    public record Outcome(List<FilterEntry> hits, String action, String severity) {

        public Outcome {
            hits = hits == null ? List.of() : List.copyOf(hits);
            action = action == null ? "" : action;
            severity = severity == null ? "" : severity;
        }

        static Outcome none() {
            return new Outcome(List.of(), "", "");
        }
    }
}
