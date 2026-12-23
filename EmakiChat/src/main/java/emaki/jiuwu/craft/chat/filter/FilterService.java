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
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;

public final class FilterService {

    private static final Map<String, Integer> ACTION_POWER = Map.of("log", 1, "warn", 2, "block", 3, "mute", 4);

    private final WordListStore store;
    private final TextNormalizer normalizer;
    private final MuteService muteService;
    private final AuditService audit;
    private final MessageAccess messages;
    private final Supplier<AppConfig> config;
    private final emaki.jiuwu.craft.chat.notify.AlertService alertService;
    private volatile Snapshot snapshot = Snapshot.empty();
    private volatile List<String> lastIssues = List.of();

    public FilterService(WordListStore store, TextNormalizer normalizer, MuteService muteService,
            AuditService audit, MessageAccess messages, Supplier<AppConfig> config,
            emaki.jiuwu.craft.chat.notify.AlertService alertService) {
        this.store = store;
        this.normalizer = normalizer;
        this.muteService = muteService;
        this.audit = audit;
        this.messages = messages;
        this.config = config;
        this.alertService = alertService;
    }

    public synchronized List<String> reload() {
        WordListStore.LoadResult result = store.load();
        List<FilterEntry> entries = new ArrayList<>(result.entries().values());
        List<String> exactTerms = new ArrayList<>();
        List<FilterEntry> exactEntries = new ArrayList<>();
        List<RegexEntry> regexEntries = new ArrayList<>();
        for (FilterEntry entry : entries) {
            if (entry.regex()) {
                Pattern pattern = Pattern.compile(entry.term());
                regexEntries.add(new RegexEntry(entry, pattern,
                        isLiteralRegex(entry.term()) ? entry.term() : null));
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

    public List<String> issues() {
        return lastIssues;
    }

    public int termCount() {
        return snapshot.exactEntries().size() + snapshot.regexEntries().size();
    }

    public List<FilterEntry> listEntries() {
        Snapshot current = snapshot;
        List<FilterEntry> entries = new ArrayList<>(current.exactEntries());
        for (RegexEntry regex : current.regexEntries()) {
            entries.add(regex.entry());
        }
        return entries;
    }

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
            if (regex.matches(message)) {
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

    public Optional<String> add(FilterEntry entry) {
        Optional<String> error = store.add(entry);
        if (error.isEmpty()) {
            reload();
        }
        return error;
    }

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

    private static boolean isLiteralRegex(String term) {
        for (int offset = 0; offset < term.length();) {
            int codePoint = term.codePointAt(offset);
            if (!Character.isLetterOrDigit(codePoint) && !Character.isWhitespace(codePoint)) {
                return false;
            }
            offset += Character.charCount(codePoint);
        }
        return true;
    }

    private record Snapshot(AhoCorasick automaton, List<FilterEntry> exactEntries,
            List<RegexEntry> regexEntries, Set<String> whitelist) {

        static Snapshot empty() {
            return new Snapshot(AhoCorasick.build(List.of()), List.of(), List.of(), Set.of());
        }
    }

    private record RegexEntry(FilterEntry entry, Pattern pattern, String literal) {

        boolean matches(String message) {
            return literal != null ? message.indexOf(literal) >= 0 : pattern.matcher(message).find();
        }
    }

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
