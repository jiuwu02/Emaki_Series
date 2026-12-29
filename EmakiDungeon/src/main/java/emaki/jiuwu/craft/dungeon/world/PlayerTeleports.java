package emaki.jiuwu.craft.dungeon.world;

import java.util.concurrent.CompletableFuture;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;

public final class PlayerTeleports {

    private PlayerTeleports() {
    }

    public static CompletableFuture<Boolean> teleport(Plugin plugin, EmakiScheduling dispatcher, Player player, Location target) {
        if (player == null || target == null || target.getWorld() == null) {
            return CompletableFuture.completedFuture(false);
        }
        Location destination = target.clone();
        CompletableFuture<Boolean> moved = new CompletableFuture<>();
        TaskToken token;
        try {
            token = dispatcher.runForEntity(plugin, player, () -> {
                if (moved.isDone()) {
                    return;
                }
                if (!player.isOnline()) {
                    moved.complete(false);
                    return;
                }
                try {
                    CompletableFuture<Boolean> pending = player.teleportAsync(destination);
                    if (pending == null) {
                        moved.complete(false);
                        return;
                    }
                    pending.whenComplete((accepted, failure) -> {
                        if (failure != null) {
                            moved.completeExceptionally(failure);
                        } else {
                            moved.complete(Boolean.TRUE.equals(accepted));
                        }
                    });
                } catch (Throwable failure) {
                    moved.completeExceptionally(failure);
                }
            }, () -> moved.complete(false));
        } catch (Throwable failure) {
            moved.completeExceptionally(failure);
            return moved;
        }
        if (token == null || token == TaskToken.UNAVAILABLE) {
            moved.complete(false);
        }
        return moved;
    }
}
