package emaki.jiuwu.craft.dungeon.team;

import org.bukkit.plugin.Plugin;

public final class TeamLifecycleRegistry {

    private TeamLifecycleRegistry() {
    }

    public static boolean register(String backendId, Plugin plugin, TeamLifecycleHook hook) {
        if (hook == null || plugin == null) {
            return false;
        }
        return switch (backendId) {
            case EmakiTeamBackend.ID -> registerBukkit(plugin, new EmakiTeamLifecycleListener(hook));
            case PartiesBackend.ID -> registerBukkit(plugin, new PartiesLifecycleListener(hook));
            case McMmoBackend.ID -> registerBukkit(plugin, new McMmoLifecycleListener(hook));
            case BetterTeamsBackend.ID -> new BetterTeamsLifecycleListener(hook).register(plugin);
            default -> false;
        };
    }

    private static boolean registerBukkit(Plugin plugin, org.bukkit.event.Listener listener) {
        try {
            plugin.getServer().getPluginManager().registerEvents(listener, plugin);
            return true;
        } catch (RuntimeException | LinkageError exception) {
            return false;
        }
    }
}
