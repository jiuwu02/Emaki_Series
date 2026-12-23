package emaki.jiuwu.craft.dungeon.chat;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.bukkit.Bukkit;

import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;

public final class ChatBackendRegistry {

    static final String ID_DEFAULT = BuiltinChatBackend.ID;

    private static final Map<String, String> PLUGIN_NAMES = new LinkedHashMap<>();
    private static final Map<String, String> FACTORY_CLASSES = new LinkedHashMap<>();

    static {
        PLUGIN_NAMES.put(EmakiChatBackend.ID, "EmakiChat");
        PLUGIN_NAMES.put(TrChatBackend.ID, "TrChat");
        PLUGIN_NAMES.put(CarbonChatBackend.ID, "CarbonChat");

        FACTORY_CLASSES.put(EmakiChatBackend.ID, EmakiChatBackend.class.getName());
        FACTORY_CLASSES.put(TrChatBackend.ID, TrChatBackend.class.getName());
        FACTORY_CLASSES.put(CarbonChatBackend.ID, CarbonChatBackend.class.getName());
    }

    private ChatBackendRegistry() {
    }

    public static Set<String> knownIds() {
        return Set.copyOf(PLUGIN_NAMES.keySet());
    }

    public static String normalize(String choice) {
        if (choice == null) {
            return ID_DEFAULT;
        }
        String trimmed = choice.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? ID_DEFAULT : trimmed;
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

    public static ChatBackend create(String id, MessageAccess messages) {
        if (ID_DEFAULT.equals(id)) {
            return new BuiltinChatBackend();
        }
        if (!PLUGIN_NAMES.containsKey(id) || !pluginRunning(id)) {
            warnFallback(messages, id);
            return new BuiltinChatBackend();
        }
        try {
            ChatBackend backend = instantiate(id);
            if (backend == null || !backend.available()) {
                warnFallback(messages, id);
                return new BuiltinChatBackend();
            }
            return backend;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException exception) {
            warnFallback(messages, id);
            return new BuiltinChatBackend();
        }
    }

    public static void warnFallback(MessageAccess messages, String id) {
        if (messages != null) {
            messages.warning(LogTag.INTEGRATION, "console.chat_plugin_fallback", Map.of("name", id));
        }
    }

    private static ChatBackend instantiate(String id) throws ReflectiveOperationException {
        String className = FACTORY_CLASSES.get(id);
        if (className == null) {
            return null;
        }
        Class<?> type = Class.forName(className, true, ChatBackendRegistry.class.getClassLoader());
        Object instance = type.getDeclaredConstructor().newInstance();
        return instance instanceof ChatBackend backend ? backend : null;
    }
}
