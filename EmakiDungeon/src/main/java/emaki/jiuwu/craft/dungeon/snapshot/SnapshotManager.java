package emaki.jiuwu.craft.dungeon.snapshot;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;

public final class SnapshotManager {

    private final SnapshotsStore snapshots;
    private final PlayersDataStore playersData;
    private final MessageAccess messages;
    private final Plugin plugin;
    private final EmakiScheduling dispatcher;

    public SnapshotManager(SnapshotsStore snapshots, PlayersDataStore playersData, MessageAccess messages,
            Plugin plugin, EmakiScheduling dispatcher) {
        this.snapshots = snapshots;
        this.playersData = playersData;
        this.messages = messages;
        this.plugin = plugin;
        this.dispatcher = dispatcher;
    }

    public void captureInitial(Player player, String instanceId, String dungeonId, String partyId) {
        PlayerSnapshot snapshot = PlayerSnapshot.capture(player, instanceId, dungeonId, partyId);
        UUID playerId = player.getUniqueId();
        snapshots.writeAsync(snapshot, playerId);
        playersData.updateAsync(playerId, data -> {
            data.setRestoreInstance(instanceId);
            data.setPartyId(partyId);
        });
    }

    public void repack(Player player, String instanceId) {
        UUID playerId = player.getUniqueId();
        if (!snapshots.exists(instanceId, playerId)) {
            return;
        }
        PlayerSnapshot snapshot = snapshots.read(instanceId, playerId);
        if (snapshot == null) {
            return;
        }
        snapshot.captureState(player);
        snapshots.writeAsync(snapshot, playerId);
    }

    public PlayerSnapshot read(String instanceId, UUID playerId) {
        return snapshots.read(instanceId, playerId);
    }

    public boolean exists(String instanceId, UUID playerId) {
        return snapshots.exists(instanceId, playerId);
    }

    public CompletableFuture<Boolean> restoreOrigin(Player player, String instanceId, boolean rollbackInventory) {
        return apply(player, instanceId, rollbackInventory, true);
    }

    public CompletableFuture<Boolean> restoreState(Player player, String instanceId, boolean rollbackInventory) {
        return apply(player, instanceId, rollbackInventory, false);
    }

    public void clearPointer(UUID playerId) {
        playersData.updateAsync(playerId, data -> data.setRestoreInstance(""));
    }

    public void clearPointerAndSnapshot(UUID playerId, String instanceId) {
        clearPointer(playerId);
        snapshots.delete(instanceId, playerId);
    }

    public String pointerOf(UUID playerId) {
        String instanceId = playersData.read(playerId).restoreInstance();
        return instanceId == null || instanceId.isEmpty() ? null : instanceId;
    }

    private CompletableFuture<Boolean> apply(Player player, String instanceId, boolean rollbackInventory, boolean originLocation) {
        UUID playerId = player.getUniqueId();
        PlayerSnapshot snapshot = snapshots.read(instanceId, playerId);
        if (snapshot == null) {
            messages.send(player, "snapshot.missing", Map.of("instance", instanceId));
            return CompletableFuture.completedFuture(false);
        }
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        TaskToken token;
        try {
            token = dispatcher.runForEntity(plugin, player, () -> {
                if (!player.isOnline()) {
                    done.complete(false);
                    return;
                }
                try {
                    if (rollbackInventory) {
                        snapshot.applyStateTo(player);
                    } else {
                        snapshot.applyVitalsTo(player);
                    }
                    Location target = originLocation ? snapshot.originLocation() : snapshot.stateLocation();
                    if (target == null) {
                        done.complete(false);
                        return;
                    }
                    CompletableFuture<Boolean> pending = player.teleportAsync(target);
                    if (pending == null) {
                        done.complete(false);
                        return;
                    }
                    pending.whenComplete((accepted, failure) -> {
                        if (failure != null) {
                            done.completeExceptionally(failure);
                        } else {
                            done.complete(Boolean.TRUE.equals(accepted));
                        }
                    });
                } catch (Throwable failure) {
                    done.completeExceptionally(failure);
                }
            }, () -> done.complete(false));
        } catch (Throwable failure) {
            done.completeExceptionally(failure);
            return done;
        }
        if (token == null || token == TaskToken.UNAVAILABLE) {
            done.complete(false);
        }
        return done;
    }
}
