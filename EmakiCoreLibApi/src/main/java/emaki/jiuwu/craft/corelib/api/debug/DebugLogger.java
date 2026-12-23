package emaki.jiuwu.craft.corelib.api.debug;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.Nullable;

import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.text.Texts;

public final class DebugLogger implements DebugLoggerAccess {

    private final Logger logger;
    private final JavaPlugin plugin;
    private final LanguageAccess languageLoader;
    @Nullable
    private LanguageAccess fallbackLoader;
    private final Set<UUID> trackedPlayers = ConcurrentHashMap.newKeySet();

    private final Set<String> enabledModules = ConcurrentHashMap.newKeySet();
    private volatile boolean globalEnabled;

    public DebugLogger(Logger logger, LanguageAccess languageLoader) {
        this(null, logger, languageLoader);
    }

    public DebugLogger(JavaPlugin plugin, LanguageAccess languageLoader) {
        this(plugin, plugin == null ? null : plugin.getLogger(), languageLoader);
    }

    private DebugLogger(JavaPlugin plugin, Logger logger, LanguageAccess languageLoader) {
        this.plugin = plugin;
        this.logger = Objects.requireNonNull(logger, "logger");
        this.languageLoader = Objects.requireNonNull(languageLoader, "languageLoader");
    }

    @Override
    public void setFallbackLoader(@Nullable LanguageAccess fallbackLoader) {
        this.fallbackLoader = fallbackLoader;
    }

    @Override
    public String resolveTemplate(String fullKey) {
        String template = languageLoader.getMessage(fullKey);
        if (fallbackLoader != null && fullKey.equals(template)) {
            template = fallbackLoader.getMessage(fullKey);
        }
        return template;
    }

    public boolean shouldLog(String module, UUID player) {
        if (DebugLoggerAccess.isGlobalAllEnabled()) {
            return true;
        }
        if (!globalEnabled) {
            return false;
        }
        String normalizedModule = Texts.lower(module);
        if (!enabledModules.isEmpty() && !enabledModules.contains(normalizedModule)) {
            return false;
        }
        return trackedPlayers.isEmpty() || player == null || trackedPlayers.contains(player);
    }

    public boolean shouldLog(String module, Player player) {
        return shouldLog(module, player == null ? null : player.getUniqueId());
    }

    public void log(String module, UUID player, String langKey, Map<String, ?> replacements) {
        if (!shouldLog(module, player)) {
            return;
        }
        String template = resolveTemplate("debug." + langKey);
        String message = replacements == null || replacements.isEmpty()
                ? template
                : Texts.formatTemplate(template, replacements);
        logConsole("debug.console.line", Map.of(
                "module", Texts.lower(module),
                "message", message
        ));
    }

    public void logRaw(String module, UUID player, String message) {
        if (!shouldLog(module, player)) {
            return;
        }
        String template = resolveTemplate("debug.dynamic");
        String rendered = "debug.dynamic".equals(template)
                ? Texts.toStringSafe(message)
                : Texts.formatTemplate(template, Map.of("message", Texts.toStringSafe(message)));
        logConsole("debug.console.line", Map.of(
                "module", Texts.lower(module),
                "message", rendered
        ));
    }

    public void logRaw(String module, Player player, String message) {
        logRaw(module, player == null ? null : player.getUniqueId(), message);
    }

    public void log(String module, UUID player, String langKey) {
        log(module, player, langKey, Map.of());
    }

    public void log(String module, Player player, String langKey, Map<String, ?> replacements) {
        log(module, player == null ? null : player.getUniqueId(), langKey, replacements);
    }

    public void log(String module, Player player, String langKey) {
        log(module, player == null ? null : player.getUniqueId(), langKey, Map.of());
    }

    public boolean addPlayer(UUID player) {
        if (player == null) {
            return false;
        }
        boolean added = trackedPlayers.add(player);
        refreshGlobalState();
        return added;
    }

    public boolean removePlayer(UUID player) {
        if (player == null) {
            return false;
        }
        boolean removed = trackedPlayers.remove(player);
        refreshGlobalState();
        return removed;
    }

    public boolean togglePlayer(UUID player) {
        if (player == null) {
            return false;
        }
        if (trackedPlayers.remove(player)) {
            refreshGlobalState();
            return false;
        }
        trackedPlayers.add(player);
        refreshGlobalState();
        return true;
    }

    public Set<UUID> trackedPlayers() {
        return Collections.unmodifiableSet(trackedPlayers);
    }

    public boolean enableModule(String module) {
        if (Texts.isBlank(module)) {
            return false;
        }
        boolean added = enabledModules.add(module.toLowerCase(Locale.ROOT));
        refreshGlobalState();
        return added;
    }

    public boolean disableModule(String module) {
        if (Texts.isBlank(module)) {
            return false;
        }
        boolean removed = enabledModules.remove(module.toLowerCase(Locale.ROOT));
        refreshGlobalState();
        return removed;
    }

    public boolean toggleModule(String module) {
        if (Texts.isBlank(module)) {
            return false;
        }
        String normalized = module.toLowerCase(Locale.ROOT);
        if (enabledModules.remove(normalized)) {
            refreshGlobalState();
            return false;
        }
        enabledModules.add(normalized);
        refreshGlobalState();
        return true;
    }

    public Set<String> enabledModules() {
        return Collections.unmodifiableSet(enabledModules);
    }

    public void enableAll() {
        trackedPlayers.clear();
        enabledModules.clear();
        globalEnabled = true;
    }

    public void disableAll() {
        trackedPlayers.clear();
        enabledModules.clear();
        globalEnabled = false;
    }

    public boolean isGlobalEnabled() {
        return globalEnabled;
    }

    private void logConsole(String langKey, Map<String, ?> replacements) {
        String template = resolveTemplate(langKey);
        if (Texts.isBlank(template) || langKey.equals(template)) {
            template = "<gray>[ <aqua>%module%</aqua> ]</gray> %message%";
        }
        String message = replacements == null || replacements.isEmpty()
                ? template
                : Texts.formatTemplate(template, replacements);
        message = LogTags.head(logger, "debug") + " " + message;
        if (plugin != null && plugin.isEnabled()) {
            Bukkit.getConsoleSender().sendMessage(MiniMessages.parse(withPrefix(message)));
            return;
        }
        logger.info(Texts.formatTemplate(message, replacements == null ? Map.of() : replacements));
    }

    private String withPrefix(String text) {
        String prefix = languageLoader.getMessage("general.prefix");
        if (Texts.isBlank(prefix) || "general.prefix".equals(prefix)) {
            prefix = "<gray>[ <gradient:#A78BFA:#60A5FA>EmakiDebug</gradient> ]</gray>";
        }
        return prefix + (prefix.endsWith(" ") ? "" : " ") + Texts.toStringSafe(text);
    }

    private void refreshGlobalState() {
        globalEnabled = !trackedPlayers.isEmpty() || !enabledModules.isEmpty();
    }
}