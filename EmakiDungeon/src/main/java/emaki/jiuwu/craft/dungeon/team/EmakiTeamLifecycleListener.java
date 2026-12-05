package emaki.jiuwu.craft.dungeon.team;

import java.util.UUID;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import emaki.jiuwu.craft.team.api.event.TeamDisbandEvent;
import emaki.jiuwu.craft.team.api.event.TeamJoinEvent;
import emaki.jiuwu.craft.team.api.event.TeamLeaveEvent;

final class EmakiTeamLifecycleListener implements Listener {

    private final TeamLifecycleHook hook;

    EmakiTeamLifecycleListener(TeamLifecycleHook hook) {
        this.hook = hook;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onJoin(TeamJoinEvent event) {
        UUID teamId = event.teamId();
        UUID playerId = event.playerId();
        if (teamId != null && playerId != null) {
            hook.onMemberJoin(teamId, playerId);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLeave(TeamLeaveEvent event) {
        UUID teamId = event.teamId();
        UUID playerId = event.playerId();
        if (teamId != null && playerId != null) {
            hook.onMemberLeave(teamId, playerId);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDisband(TeamDisbandEvent event) {
        UUID teamId = event.teamId();
        if (teamId != null) {
            hook.onTeamDisband(teamId);
        }
    }
}
