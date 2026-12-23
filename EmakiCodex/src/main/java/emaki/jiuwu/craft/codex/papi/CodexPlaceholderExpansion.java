package emaki.jiuwu.craft.codex.papi;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.bukkit.OfflinePlayer;

import emaki.jiuwu.craft.codex.EmakiCodexPlugin;
import emaki.jiuwu.craft.codex.codex.loader.CodexCategoryLoader;
import emaki.jiuwu.craft.codex.codex.model.CodexCategory;
import emaki.jiuwu.craft.codex.codex.model.CodexEntryState;
import emaki.jiuwu.craft.codex.codex.model.PlayerCodex;
import emaki.jiuwu.craft.codex.codex.service.CodexEntryService.EntryProgress;
import emaki.jiuwu.craft.corelib.api.math.Numbers;
import emaki.jiuwu.craft.corelib.api.placeholder.AbstractEmakiPlaceholderExpansion;

public final class CodexPlaceholderExpansion extends AbstractEmakiPlaceholderExpansion {

    private final EmakiCodexPlugin plugin;

    public CodexPlaceholderExpansion(EmakiCodexPlugin plugin) {
        super(plugin);
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "emakicodex";
    }

    @Override
    public String getAuthor() {
        return "JiuWu";
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        if (params == null || player == null || player.getUniqueId() == null) {
            return "";
        }
        UUID playerId = player.getUniqueId();
        String lower = params.toLowerCase(Locale.ROOT);
        PlayerCodex codex = plugin.codexStore() == null ? null : plugin.codexStore().cached(playerId);
        return switch (lower) {
            case "unlocked" -> String.valueOf(count(codex, true, false, false));
            case "activated" -> String.valueOf(count(codex, false, true, false));
            case "claimed" -> String.valueOf(count(codex, false, false, true));
            case "total" -> String.valueOf(total());
            case "percent" -> percent(codex);
            default -> categoryScoped(codex, lower);
        };
    }

    private Map<String, CodexCategory> categories() {
        CodexCategoryLoader loader = plugin.codexCategoryLoader();
        return loader == null ? Map.of() : loader.all();
    }

    private int total() {
        int total = 0;
        for (CodexCategory category : categories().values()) {
            total += category.entries().size();
        }
        return total;
    }

    private int count(PlayerCodex codex, boolean unlocked, boolean activated, boolean claimed) {
        int count = 0;
        for (CodexCategory category : categories().values()) {
            count += categoryCount(codex, category, unlocked, activated, claimed);
        }
        return count;
    }

    private int categoryCount(PlayerCodex codex, CodexCategory category,
            boolean unlocked, boolean activated, boolean claimed) {
        int count = 0;
        for (String entryId : category.entries().keySet()) {
            CodexEntryState state = codex == null ? null : codex.state(category.categoryId(), entryId);
            if (matches(state, unlocked, activated, claimed)) {
                count++;
            }
        }
        return count;
    }

    private static boolean matches(CodexEntryState state, boolean unlocked, boolean activated, boolean claimed) {
        if (state == null) {
            return false;
        }
        if (unlocked) {
            return true;
        }
        if (claimed) {
            return state.claimed();
        }
        return activated && state.activated();
    }

    private String percent(PlayerCodex codex) {
        int total = total();
        if (total <= 0) {
            return "0";
        }
        double percent = (double) count(codex, false, true, false) / total * 100D;
        return String.format(Locale.ROOT, "%.1f", Numbers.clamp(percent, 0D, 100D));
    }

    private String categoryScoped(PlayerCodex codex, String lower) {
        CodexCategory category = null;
        String matchedId = "";
        for (CodexCategory candidate : categories().values()) {
            String id = candidate.categoryId().toLowerCase(Locale.ROOT);
            if (lower.startsWith(id + "_") && id.length() > matchedId.length()) {
                category = candidate;
                matchedId = id;
            }
        }
        if (category == null) {
            return "";
        }
        String remainder = lower.substring(matchedId.length() + 1);
        if (remainder.equals("unlocked")) {
            return String.valueOf(categoryCount(codex, category, true, false, false));
        }
        if (remainder.equals("total")) {
            return String.valueOf(category.entries().size());
        }
        return entryScoped(codex, category, remainder);
    }

    private String entryScoped(PlayerCodex codex, CodexCategory category, String remainder) {
        for (String entryId : category.entries().keySet()) {
            String prefix = entryId.toLowerCase(Locale.ROOT) + "_";
            if (!remainder.startsWith(prefix)) {
                continue;
            }
            String field = remainder.substring(prefix.length());
            CodexEntryState state = codex == null ? null : codex.state(category.categoryId(), entryId);
            EntryProgress progress = progress(state);
            return switch (field) {
                case "state" -> progress.name().toLowerCase(Locale.ROOT);
                case "unlocked" -> String.valueOf(progress != EntryProgress.LOCKED);
                case "activated" -> String.valueOf(state != null && state.activated());
                case "claimed" -> String.valueOf(state != null && state.claimed());
                default -> "";
            };
        }
        return "";
    }

    private static EntryProgress progress(CodexEntryState state) {
        if (state == null) {
            return EntryProgress.LOCKED;
        }
        if (state.claimed()) {
            return EntryProgress.CLAIMED;
        }
        return state.activated() ? EntryProgress.ACTIVATED : EntryProgress.UNLOCKED;
    }
}
