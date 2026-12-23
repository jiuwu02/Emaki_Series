package emaki.jiuwu.craft.corelib.api.metrics;

import org.bukkit.plugin.java.JavaPlugin;

/** Public lifecycle handle for an optional CoreLib metrics registration. */
public interface MetricsRegistration extends AutoCloseable {

    /** Plugin that owns this registration. */
    JavaPlugin plugin();

    /** bStats plugin id requested by the owner. */
    int pluginId();

    /** Whether metrics are active and the handle has not been closed. */
    boolean active();

    /** Whether this handle has been closed. */
    boolean closed();

    @Override
    void close();

    /** Returns an inactive handle when CoreLib metrics are unavailable. */
    static MetricsRegistration unavailable(JavaPlugin plugin, int pluginId) {
        return new MetricsRegistration() {
            @Override
            public JavaPlugin plugin() { return plugin; }

            @Override
            public int pluginId() { return pluginId; }

            @Override
            public boolean active() { return false; }

            @Override
            public boolean closed() { return false; }

            @Override
            public void close() { }
        };
    }
}
