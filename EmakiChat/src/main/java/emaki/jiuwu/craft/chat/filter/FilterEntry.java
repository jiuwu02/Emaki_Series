package emaki.jiuwu.craft.chat.filter;

import java.util.Locale;
import java.util.Set;

public record FilterEntry(String id, String term, String action, String severity,
        Set<String> scopes, boolean regex) {

    public static final Set<String> ACTIONS = Set.of("log", "warn", "block", "mute");
    public static final Set<String> SEVERITIES = Set.of("low", "mid", "high");

    public FilterEntry {
        term = term == null ? "" : term;
        action = action == null ? "block" : action.toLowerCase(Locale.ROOT);
        severity = severity == null ? "mid" : severity.toLowerCase(Locale.ROOT);
        scopes = scopes == null || scopes.isEmpty() ? Set.of("global") : Set.copyOf(scopes);
    }

    public int severityRank() {
        return switch (severity) {
            case "low" -> 1;
            case "high" -> 3;
            default -> 2;
        };
    }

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
