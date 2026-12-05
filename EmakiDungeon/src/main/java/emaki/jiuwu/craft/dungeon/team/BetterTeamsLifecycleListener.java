package emaki.jiuwu.craft.dungeon.team;

import java.util.UUID;

import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.EventExecutor;
import org.bukkit.plugin.Plugin;

final class BetterTeamsLifecycleListener implements Listener {

    private static final String JOIN_CLASS = "com.booksaw.betterTeams.customEvents.PlayerJoinTeamEvent";
    private static final String LEAVE_CLASS = "com.booksaw.betterTeams.customEvents.post.PostPlayerLeaveTeamEvent";
    private static final String DISBAND_CLASS = "com.booksaw.betterTeams.customEvents.post.PostDisbandTeamEvent";

    private final TeamLifecycleHook hook;

    BetterTeamsLifecycleListener(TeamLifecycleHook hook) {
        this.hook = hook;
    }

    boolean register(Plugin plugin) {
        boolean any = false;
        any |= registerOne(plugin, JOIN_CLASS, "onJoin");
        any |= registerOne(plugin, LEAVE_CLASS, "onLeave");
        any |= registerOne(plugin, DISBAND_CLASS, "onDisband");
        return any;
    }

    private boolean registerOne(Plugin plugin, String className, String methodName) {
        try {
            Class<?> eventClass = Class.forName(className);
            if (!Event.class.isAssignableFrom(eventClass)) {
                return false;
            }
            EventExecutor executor = (listener, event) -> dispatch(methodName, event);
            plugin.getServer().getPluginManager().registerEvent(
                    eventClass.asSubclass(Event.class), this, EventPriority.MONITOR, executor, plugin, true);
            return true;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return false;
        }
    }

    private void dispatch(String methodName, Event event) {
        try {
            switch (methodName) {
                case "onJoin" -> handlePlayerEvent(event, true);
                case "onLeave" -> handlePlayerEvent(event, false);
                case "onDisband" -> handleDisband(event);
                default -> {
                }
            }
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return;
        }
    }

    private void handlePlayerEvent(Event event, boolean join) throws ReflectiveOperationException {
        Object team = event.getClass().getMethod("getTeam").invoke(event);
        Object teamPlayer = event.getClass().getMethod("getTeamPlayer").invoke(event);
        UUID teamId = teamIdOf(team);
        UUID playerId = playerIdOf(teamPlayer);
        if (teamId == null || playerId == null) {
            return;
        }
        if (join) {
            hook.onMemberJoin(teamId, playerId);
        } else {
            hook.onMemberLeave(teamId, playerId);
        }
    }

    private void handleDisband(Event event) throws ReflectiveOperationException {
        Object team = event.getClass().getMethod("getTeam").invoke(event);
        UUID teamId = teamIdOf(team);
        if (teamId != null) {
            hook.onTeamDisband(teamId);
        }
    }

    private static UUID teamIdOf(Object team) throws ReflectiveOperationException {
        if (team == null) {
            return null;
        }
        Object name = team.getClass().getMethod("getName").invoke(team);
        return name == null ? null : UUID.nameUUIDFromBytes(("betterteams:" + name)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static UUID playerIdOf(Object teamPlayer) throws ReflectiveOperationException {
        if (teamPlayer == null) {
            return null;
        }
        Object uuid = teamPlayer.getClass().getMethod("getPlayerUUID").invoke(teamPlayer);
        return uuid instanceof UUID value ? value : null;
    }
}
