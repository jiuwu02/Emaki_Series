package emaki.jiuwu.craft.team.listener;

import org.bukkit.Location;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import emaki.jiuwu.craft.team.service.TeleportService;

public final class WarmupListener implements Listener {

    private final TeleportService teleports;

    public WarmupListener(TeleportService teleports) {
        this.teleports = teleports;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!teleports.hasWarmup(event.getPlayer().getUniqueId())) {
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) {
            teleports.cancelWarmup(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (teleports.hasWarmup(event.getPlayer().getUniqueId())) {
            teleports.cancelWarmup(event.getPlayer().getUniqueId(), "teleport.warmup_teleport");
        }
    }
}
