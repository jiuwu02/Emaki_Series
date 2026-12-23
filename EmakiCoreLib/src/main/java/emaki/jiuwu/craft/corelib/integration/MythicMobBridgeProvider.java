package emaki.jiuwu.craft.corelib.integration;
import emaki.jiuwu.craft.corelib.api.integration.NoopMythicMobBridge;

import org.bukkit.Bukkit;
import org.bukkit.entity.LivingEntity;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.corelib.api.integration.MythicMobBridge;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import java.util.Map;
import java.util.logging.Level;

public final class MythicMobBridgeProvider implements MythicMobBridge {

    private static final String PLUGIN_NAME = "MythicMobs";
    private static final MythicMobBridge NOOP = new NoopMythicMobBridge();

    private final JavaPlugin owner;
    private volatile MythicMobBridge delegate;
    private volatile boolean failed;

    public MythicMobBridgeProvider(JavaPlugin owner) {
        this.owner = owner;
    }

    @Override
    public boolean available() {
        return resolveDelegate().available();
    }

    @Override
    public MythicMobSnapshot snapshot(LivingEntity entity) {
        return resolveDelegate().snapshot(entity);
    }

    private MythicMobBridge resolveDelegate() {
        MythicMobBridge current = delegate;
        if (current != null) {
            return current;
        }
        if (failed || !isPluginEnabled()) {
            return NOOP;
        }
        synchronized (this) {
            current = delegate;
            if (current != null) {
                return current;
            }
            try {
                current = new MythicMobBridgeApi();
                delegate = current;
                return current;
            } catch (LinkageError exception) {
                failed = true;
                if (owner != null) {
                    LogTags.send(owner, LogTag.INTEGRATION, Level.WARNING, "integration.mythicmobs_bridge_init_failed", Map.of("error", Texts.toStringSafe(exception.getMessage())));
                }
                return NOOP;
            }
        }
    }

    private boolean isPluginEnabled() {
        Plugin plugin = Bukkit.getPluginManager().getPlugin(PLUGIN_NAME);
        return plugin != null && plugin.isEnabled();
    }
}
