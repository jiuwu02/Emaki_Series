package emaki.jiuwu.craft.corelib.api.debug;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;

/** Public debug logging contract for module code. */
public interface DebugLoggerAccess {
    AtomicBoolean GLOBAL_ALL_ENABLED = new AtomicBoolean();

    static void setGlobalAllEnabled(boolean enabled) {
        GLOBAL_ALL_ENABLED.set(enabled);
    }

    static boolean isGlobalAllEnabled() {
        return GLOBAL_ALL_ENABLED.get();
    }

    void setFallbackLoader(@Nullable LanguageAccess fallbackLoader);
    boolean shouldLog(String module, @Nullable UUID player);
    boolean shouldLog(String module, @Nullable Player player);
    void log(String module, @Nullable UUID player, String langKey, @Nullable Map<String, ?> replacements);
    void logRaw(String module, @Nullable UUID player, String message);
    void logRaw(String module, @Nullable Player player, String message);
    void log(String module, @Nullable UUID player, String langKey);
    void log(String module, @Nullable Player player, String langKey, @Nullable Map<String, ?> replacements);
    void log(String module, @Nullable Player player, String langKey);
    boolean addPlayer(@Nullable UUID player);
    boolean removePlayer(@Nullable UUID player);
    boolean togglePlayer(@Nullable UUID player);
    Set<UUID> trackedPlayers();
    boolean enableModule(String module);
    boolean disableModule(String module);
    boolean toggleModule(String module);
    Set<String> enabledModules();
    void enableAll();
    void disableAll();
    boolean isGlobalEnabled();
    String resolveTemplate(String fullKey);
}
