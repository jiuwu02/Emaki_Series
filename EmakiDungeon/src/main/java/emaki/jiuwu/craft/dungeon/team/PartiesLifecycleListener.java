package emaki.jiuwu.craft.dungeon.team;

import java.util.UUID;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import com.alessiodp.parties.api.events.bukkit.party.BukkitPartiesPartyPostDeleteEvent;
import com.alessiodp.parties.api.events.bukkit.player.BukkitPartiesPlayerPostJoinEvent;
import com.alessiodp.parties.api.events.bukkit.player.BukkitPartiesPlayerPostLeaveEvent;
import com.alessiodp.parties.api.interfaces.Party;
import com.alessiodp.parties.api.interfaces.PartyPlayer;

final class PartiesLifecycleListener implements Listener {

    private final TeamLifecycleHook hook;

    PartiesLifecycleListener(TeamLifecycleHook hook) {
        this.hook = hook;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(BukkitPartiesPlayerPostJoinEvent event) {
        UUID teamId = idOf(event.getParty());
        UUID playerId = idOf(event.getPartyPlayer());
        if (teamId != null && playerId != null) {
            hook.onMemberJoin(teamId, playerId);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onLeave(BukkitPartiesPlayerPostLeaveEvent event) {
        UUID teamId = idOf(event.getParty());
        UUID playerId = idOf(event.getPartyPlayer());
        if (teamId != null && playerId != null) {
            hook.onMemberLeave(teamId, playerId);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDisband(BukkitPartiesPartyPostDeleteEvent event) {
        UUID teamId = idOf(event.getParty());
        if (teamId != null) {
            hook.onTeamDisband(teamId);
        }
    }

    private static UUID idOf(Party party) {
        return party == null ? null : party.getId();
    }

    private static UUID idOf(PartyPlayer player) {
        return player == null ? null : player.getPlayerUUID();
    }
}
