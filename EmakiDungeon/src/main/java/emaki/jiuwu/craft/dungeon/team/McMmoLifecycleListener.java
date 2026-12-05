package emaki.jiuwu.craft.dungeon.team;

import java.util.UUID;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import com.gmail.nossr50.events.party.McMMOPartyChangeEvent;

final class McMmoLifecycleListener implements Listener {

    private final TeamLifecycleHook hook;

    McMmoLifecycleListener(TeamLifecycleHook hook) {
        this.hook = hook;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPartyChange(McMMOPartyChangeEvent event) {
        Player player = event.getPlayer();
        if (player == null) {
            return;
        }
        UUID playerId = player.getUniqueId();
        String oldParty = event.getOldParty();
        String newParty = event.getNewParty();
        if (oldParty != null && !oldParty.isEmpty()) {
            hook.onMemberLeave(McMmoBackend.uuidOf(oldParty), playerId);
        }
        if (newParty != null && !newParty.isEmpty()) {
            hook.onMemberJoin(McMmoBackend.uuidOf(newParty), playerId);
        }
    }
}
