package emaki.jiuwu.craft.dungeon.team;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.bukkit.Bukkit;

import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.dungeon.party.PartyService;

public final class TeamBackendRegistry {

    private static final Map<String, String> PLUGIN_NAMES = new LinkedHashMap<>();
    private static final Map<String, String> FACTORY_CLASSES = new LinkedHashMap<>();

    static {
        PLUGIN_NAMES.put(EmakiTeamBackend.ID, "EmakiTeam");
        PLUGIN_NAMES.put(PartiesBackend.ID, "Parties");
        PLUGIN_NAMES.put(BetterTeamsBackend.ID, "BetterTeams");
        PLUGIN_NAMES.put(McMmoBackend.ID, "mcMMO");

        FACTORY_CLASSES.put(EmakiTeamBackend.ID, EmakiTeamBackend.class.getName());
        FACTORY_CLASSES.put(PartiesBackend.ID, PartiesBackend.class.getName());
        FACTORY_CLASSES.put(BetterTeamsBackend.ID, BetterTeamsBackend.class.getName());
        FACTORY_CLASSES.put(McMmoBackend.ID, McMmoBackend.class.getName());
    }

    private TeamBackendRegistry() {
    }

    public static Set<String> knownIds() {
        return Set.copyOf(PLUGIN_NAMES.keySet());
    }

    public static String normalize(String choice) {
        if (choice == null) {
            return BuiltinTeamBackend.ID;
        }
        String trimmed = choice.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? BuiltinTeamBackend.ID : trimmed;
    }

    public static String pluginNameOf(String id) {
        return PLUGIN_NAMES.get(id);
    }

    public static boolean isExternal(String id) {
        return PLUGIN_NAMES.containsKey(id);
    }

    public static boolean pluginRunning(String id) {
        String pluginName = PLUGIN_NAMES.get(id);
        return pluginName != null && Bukkit.getPluginManager().isPluginEnabled(pluginName);
    }

    public static TeamBackend create(String id, PartyService builtin, MessageAccess messages) {
        if (BuiltinTeamBackend.ID.equals(id)) {
            return new BuiltinTeamBackend(builtin);
        }
        if (!PLUGIN_NAMES.containsKey(id)) {
            warnFallback(messages, "console.team_plugin_fallback", id);
            return new BuiltinTeamBackend(builtin);
        }
        if (!pluginRunning(id)) {
            warnFallback(messages, "console.team_plugin_fallback", id);
            return new BuiltinTeamBackend(builtin);
        }
        try {
            TeamBackend backend = instantiate(id);
            if (backend == null || !backend.available()) {
                warnFallback(messages, "console.team_plugin_fallback", id);
                return new BuiltinTeamBackend(builtin);
            }
            return backend;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException exception) {
            warnFallback(messages, "console.team_plugin_fallback", id);
            return new BuiltinTeamBackend(builtin);
        }
    }

    private static TeamBackend instantiate(String id) throws ReflectiveOperationException {
        String className = FACTORY_CLASSES.get(id);
        if (className == null) {
            return null;
        }
        Class<?> type = Class.forName(className, true, TeamBackendRegistry.class.getClassLoader());
        Object instance = type.getDeclaredConstructor().newInstance();
        return instance instanceof TeamBackend backend ? backend : null;
    }

    private static void warnFallback(MessageAccess messages, String key, String name) {
        if (messages != null) {
            messages.warning(LogTag.INTEGRATION, key, Map.of("name", name));
        }
    }
}
