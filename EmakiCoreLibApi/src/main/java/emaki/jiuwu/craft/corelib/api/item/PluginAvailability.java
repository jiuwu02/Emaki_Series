package emaki.jiuwu.craft.corelib.api.item;

import org.bukkit.Bukkit;

@FunctionalInterface
public interface PluginAvailability {

    PluginAvailability BUKKIT = pluginName -> {
        var pluginManager = Bukkit.getPluginManager();
        return pluginManager != null && pluginManager.isPluginEnabled(pluginName);
    };

    boolean isPluginEnabled(String pluginName);
}