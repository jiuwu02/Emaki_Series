package emaki.jiuwu.craft.dungeon.guard;

import java.util.List;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;
import emaki.jiuwu.craft.dungeon.instance.InstanceState;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceRegistry;
import emaki.jiuwu.craft.dungeon.world.PlayerTeleports;

public final class BoundaryGuard {

    private static final long SWEEP_PERIOD_TICKS = 20L;

    private final Plugin plugin;
    private final EmakiScheduling dispatcher;
    private final InstanceRegistry registry;
    private final TeleportGuard teleportGuard;
    private final MessageAccess messages;
    private TaskToken sweepTask = TaskToken.UNAVAILABLE;

    public BoundaryGuard(Plugin plugin,
            EmakiScheduling dispatcher,
            InstanceRegistry registry,
            TeleportGuard teleportGuard,
            MessageAccess messages) {
        this.plugin = plugin;
        this.dispatcher = dispatcher;
        this.registry = registry;
        this.teleportGuard = teleportGuard;
        this.messages = messages;
    }

    public void start() {
        sweepTask = dispatcher.runGlobalTimer(plugin, this::sweep, SWEEP_PERIOD_TICKS, SWEEP_PERIOD_TICKS);
    }

    public void shutdown() {
        sweepTask.cancel();
    }

    private void sweep() {
        for (DungeonInstance instance : registry.all()) {
            if (instance.state() != InstanceState.RUNNING) {
                continue;
            }
            World world = Bukkit.getWorld(instance.instanceId());
            if (world == null) {
                continue;
            }
            for (Player player : List.copyOf(Bukkit.getOnlinePlayers())) {
                if (!world.equals(player.getWorld())) {
                    continue;
                }
                dispatcher.runForEntity(plugin, player, () -> pullBack(world, player), () -> {
                });
            }
        }
    }

    private void pullBack(World world, Player player) {
        if (!player.isOnline() || !world.equals(player.getWorld())) {
            return;
        }
        Location location = player.getLocation();
        if (world.getWorldBorder().isInside(location)) {
            return;
        }
        teleportGuard.permit(player.getUniqueId());
        PlayerTeleports.teleport(plugin, dispatcher, player, world.getSpawnLocation()).whenComplete((moved, error) -> {
            if (Boolean.TRUE.equals(moved)) {
                dispatcher.runForEntity(plugin, player, () -> {
                    if (player.isOnline()) {
                        messages.send(player, "guard.boundary_pullback", Map.of());
                    }
                }, () -> {
                });
            }
        });
    }
}
