package emaki.jiuwu.craft.team.chat;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.bukkit.Bukkit;

import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;

public final class TeamChatBackendRegistry {

    private static final Map<String, String> PLUGIN_NAMES = new LinkedHashMap<>();

    static {
        PLUGIN_NAMES.put(EmakiChatTeamChatBackend.ID, "EmakiChat");
        PLUGIN_NAMES.put(TrChatTeamChatBackend.ID, "TrChat");
        PLUGIN_NAMES.put(CarbonChatTeamChatBackend.ID, "CarbonChat");
    }

    private TeamChatBackendRegistry() {
    }

    public static Set<String> knownIds() {
        return Set.copyOf(PLUGIN_NAMES.keySet());
    }

    public static String normalize(String choice) {
        if (choice == null) {
            return BuiltinTeamChatBackend.ID;
        }
        String trimmed = choice.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? BuiltinTeamChatBackend.ID : trimmed;
    }

    public static boolean isExternal(String id) {
        return PLUGIN_NAMES.containsKey(id);
    }

    public static boolean pluginRunning(String id) {
        String pluginName = PLUGIN_NAMES.get(id);
        return pluginName != null && Bukkit.getPluginManager().isPluginEnabled(pluginName);
    }

    public static TeamChatBackend create(String id, TeamChatSessionSync sessions, String thirdPartyChannelId,
            MessageAccess messages) {
        if (BuiltinTeamChatBackend.ID.equals(id)) {
            return new BuiltinTeamChatBackend();
        }
        if (!PLUGIN_NAMES.containsKey(id) || !pluginRunning(id)) {
            warnFallback(messages, id);
            return new BuiltinTeamChatBackend();
        }
        try {
            TeamChatBackend backend = instantiate(id, sessions, thirdPartyChannelId);
            if (backend == null || !backend.available()) {
                warnFallback(messages, id);
                return new BuiltinTeamChatBackend();
            }
            return backend;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException exception) {
            warnFallback(messages, id);
            return new BuiltinTeamChatBackend();
        }
    }

    public static void warnFallback(MessageAccess messages, String id) {
        if (messages != null) {
            messages.warning(LogTag.INTEGRATION, "console.chat_plugin_fallback", Map.of("name", id));
        }
    }

    private static TeamChatBackend instantiate(String id, TeamChatSessionSync sessions, String thirdPartyChannelId)
            throws ReflectiveOperationException {
        return switch (id) {
            case EmakiChatTeamChatBackend.ID -> new EmakiChatTeamChatBackend(sessions);
            case TrChatTeamChatBackend.ID -> new TrChatTeamChatBackend(thirdPartyChannelId);
            case CarbonChatTeamChatBackend.ID -> new CarbonChatTeamChatBackend(thirdPartyChannelId);
            default -> null;
        };
    }
}
