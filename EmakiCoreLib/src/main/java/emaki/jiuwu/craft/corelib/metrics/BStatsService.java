package emaki.jiuwu.craft.corelib.metrics;

import emaki.jiuwu.craft.corelib.api.metrics.BStatsRegistration;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bstats.bukkit.Metrics;
import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.log.LogTag;

public final class BStatsService {

    private final Logger logger;
    private final MessageAccess messages;
    private final Map<JavaPlugin, BStatsRegistration> registrations = new ConcurrentHashMap<>();

    public BStatsService(JavaPlugin owner, MessageAccess messages) {
        this.logger = owner.getLogger();
        this.messages = messages;
    }

    public BStatsRegistration register(JavaPlugin plugin, int pluginId) {
        if (plugin == null || pluginId <= 0) {
            return BStatsRegistration.noop(plugin, pluginId);
        }
        BStatsRegistration previous = registrations.remove(plugin);
        if (previous != null) {
            previous.close();
        }
        try {
            Metrics metrics = new Metrics(plugin, pluginId);
            BStatsRegistration registration = BStatsRegistration.active(plugin, pluginId, () -> {
                try {
                    metrics.shutdown();
                    info("console.bstats_closed", replacements(plugin, pluginId, null));
                } catch (Throwable throwable) {
                    fine("console.bstats_close_failed", replacements(plugin, pluginId, throwable), throwable);
                } finally {
                    registrations.remove(plugin);
                }
            });
            registrations.put(plugin, registration);
            info("console.bstats_registered", replacements(plugin, pluginId, null));
            return registration;
        } catch (Throwable throwable) {
            warning("console.bstats_register_failed", replacements(plugin, pluginId, throwable));
            fine("console.bstats_register_failed", replacements(plugin, pluginId, throwable), throwable);
            return BStatsRegistration.noop(plugin, pluginId);
        }
    }

    public void shutdownAll() {
        for (BStatsRegistration registration : List.copyOf(registrations.values())) {
            registration.close();
        }
        registrations.clear();
    }

    private Map<String, String> replacements(JavaPlugin plugin, int pluginId, Throwable throwable) {
        return Map.of(
                "plugin", plugin == null ? "未知" : plugin.getName(),
                "plugin_id", String.valueOf(pluginId),
                "error", errorMessage(throwable)
        );
    }

    private String errorMessage(Throwable throwable) {
        if (throwable == null) {
            return "none";
        }
        String message = throwable.getMessage();
        return throwable.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message);
    }

    private void info(String key, Map<String, ?> replacements) {
        if (messages == null) {
            LogTags.sendRaw(logger, LogTag.METRICS, Level.INFO, key);
            return;
        }
        messages.info(LogTag.METRICS, key, replacements);
    }

    private void warning(String key, Map<String, ?> replacements) {
        if (messages == null) {
            LogTags.sendRaw(logger, LogTag.METRICS, Level.WARNING, key);
            return;
        }
        messages.warning(LogTag.METRICS, key, replacements);
    }

    private void fine(String key, Map<String, ?> replacements, Throwable throwable) {
        String message = messages == null ? LogTags.head(logger, "metrics") + " " + key
                : MiniMessages.plain(MiniMessages.parse(messages.message(key, replacements)));
        if (throwable == null) {
            logger.fine(message);
            return;
        }
        logger.log(Level.FINE, message, throwable);
    }
}
