package emaki.jiuwu.craft.corelib.api.plugin;

import java.nio.file.Path;
import java.util.Map;
import java.util.logging.Logger;

import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerProvider;
import emaki.jiuwu.craft.corelib.api.log.EmakiLog;
import emaki.jiuwu.craft.corelib.api.runtime.RuntimeComponents;
import emaki.jiuwu.craft.corelib.api.service.EmakiServiceRegistry;

public abstract class AbstractEmakiPlugin extends JavaPlugin implements EmakiServiceRegistry, DebugLoggerProvider {

    private volatile Map<Class<?>, Object> serviceRegistry = Map.of();
    private DebugLoggerAccess debugLogger;

    @Override
    public Logger getLogger() {
        return EmakiLog.of(this);
    }

    public Path dataPath(String first, String... more) {
        return getDataFolder().toPath().resolve(Path.of(first, more));
    }

    @Override
    public <T> T getService(Class<T> type) {
        if (type == null) {
            return null;
        }
        Object service = serviceRegistry.get(type);
        return type.isInstance(service) ? type.cast(service) : null;
    }

    protected final void registerServices(Map<Class<?>, Object> services) {
        serviceRegistry = services == null ? Map.of() : Map.copyOf(services);
    }

    protected final void registerServices(RuntimeComponents components) {
        registerServices(components == null ? Map.of() : components.services());
    }

    @Override
    public DebugLoggerAccess debugLogger() {
        return debugLogger;
    }

    protected final void setDebugLogger(DebugLoggerAccess debugLogger) {
        this.debugLogger = debugLogger;
    }
}