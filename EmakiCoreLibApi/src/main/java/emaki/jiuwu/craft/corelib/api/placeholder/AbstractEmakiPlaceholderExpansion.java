package emaki.jiuwu.craft.corelib.api.placeholder;

import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;

/** Placeholder expansion contract without a hard dependency on PlaceholderAPI. */
public abstract class AbstractEmakiPlaceholderExpansion {

    private final JavaPlugin plugin;

    protected AbstractEmakiPlaceholderExpansion(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    protected final JavaPlugin plugin() {
        return plugin;
    }

    public abstract String getIdentifier();

    public @NotNull String getAuthor() {
        return "Emaki";
    }

    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    public boolean persist() {
        return true;
    }

    public String onRequest(OfflinePlayer player, String params) {
        if (player != null && player.isOnline()) {
            return onPlaceholderRequest(player.getPlayer(), params);
        }
        return onPlaceholderRequest(null, params);
    }

    public String onPlaceholderRequest(Player player, String params) {
        return null;
    }

    public final boolean register() {
        return EmakiCoreLibApi.registerPlaceholderExpansion(this);
    }

    public final void unregister() {
        EmakiCoreLibApi.unregisterPlaceholderExpansion(this);
    }
}
