package emaki.jiuwu.craft.dungeon.recovery;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.dungeon.action.ActionBridge;
import emaki.jiuwu.craft.dungeon.audit.AuditService;
import emaki.jiuwu.craft.dungeon.config.AppConfig;
import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceRegistry;
import emaki.jiuwu.craft.dungeon.script.ScriptRuntimeManager;
import emaki.jiuwu.craft.dungeon.snapshot.SnapshotManager;
import emaki.jiuwu.craft.dungeon.team.TeamAccess;
import emaki.jiuwu.craft.dungeon.tempitem.TempItemManager;
import emaki.jiuwu.craft.dungeon.trigger.TriggerType;

public final class RecoveryService {

    private final SnapshotManager snapshots;
    private final InstanceRegistry registry;
    private final MessageAccess messages;
    private final DebugLoggerAccess debug;
    private final Consumer<UUID> teleportPermit;
    private final Plugin plugin;
    private final EmakiScheduling dispatcher;
    private volatile ActionBridge actionBridge;
    private volatile TempItemManager tempItems;
    private volatile BiFunction<String, UUID, Boolean> stagingClear;
    private volatile ScriptRuntimeManager scriptManager;
    private volatile AuditService audit;
    private final Supplier<AppConfig> appConfigSupplier;
    private final Map<UUID, Long> disconnectedAt = new ConcurrentHashMap<>();

    public void bindAudit(AuditService audit) {
        this.audit = audit;
    }

    public void bindScriptManager(ScriptRuntimeManager scriptManager) {
        this.scriptManager = scriptManager;
    }

    private void fireTrigger(TriggerType type,
            DungeonInstance instance, Map<String, String> context) {
        if (scriptManager != null && instance != null) {
            scriptManager.fireTrigger(type, instance.instanceId(), instance.dungeonId(), context);
        }
    }

    public void bindStaging(BiFunction<String, UUID, Boolean> stagingClear) {
        this.stagingClear = stagingClear;
    }

    public void bindTempItems(TempItemManager tempItems) {
        this.tempItems = tempItems;
    }

    public String pointerOf(UUID playerId) {
        return snapshots.pointerOf(playerId);
    }

    public RecoveryService(SnapshotManager snapshots,
            InstanceRegistry registry,
            MessageAccess messages,
            DebugLoggerAccess debug,
            Consumer<UUID> teleportPermit,
            Supplier<AppConfig> appConfigSupplier,
            Plugin plugin,
            EmakiScheduling dispatcher) {
        this.snapshots = snapshots;
        this.registry = registry;
        this.messages = messages;
        this.debug = debug;
        this.teleportPermit = teleportPermit;
        this.appConfigSupplier = appConfigSupplier;
        this.plugin = plugin;
        this.dispatcher = dispatcher;
    }

    public void bindActionBridge(ActionBridge actionBridge) {
        this.actionBridge = actionBridge;
    }

    public void onQuit(Player player) {
        String pointer = snapshots.pointerOf(player.getUniqueId());
        if (pointer == null) {
            return;
        }
        DungeonInstance instance = registry.get(pointer);
        if (instance == null) {
            return;
        }
        snapshots.repack(player, pointer);
        disconnectedAt.put(player.getUniqueId(), System.currentTimeMillis());
        debug.log("dungeon", player, "snapshot_repacked", Map.of("instance", pointer));
        fireTrigger(TriggerType.onDisconnect, instance,
                Map.of("player", String.valueOf(player.getUniqueId())));
    }

    public void onJoin(Player player) {
        UUID playerId = player.getUniqueId();
        String pointer = snapshots.pointerOf(playerId);
        if (pointer == null) {
            disconnectedAt.remove(playerId);
            return;
        }
        Long quitAt = disconnectedAt.remove(playerId);
        int graceSeconds = appConfigSupplier.get().reconnectGraceSeconds();
        boolean graceExpired = graceSeconds > 0 && quitAt != null
                && System.currentTimeMillis() - quitAt > graceSeconds * 1000L;
        DungeonInstance instance = registry.get(pointer);
        if (!graceExpired && instance != null && belongsTo(playerId, instance)) {
            teleportPermit.accept(playerId);
            snapshots.restoreState(player, pointer, true).whenComplete((moved, error) -> {
                if (error != null || !Boolean.TRUE.equals(moved)) {
                    debug.logRaw("dungeon", playerId, "reconnect_restore_failed | instance=" + pointer);
                    return;
                }
                dispatcher.runForEntity(plugin, player, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    messages.send(player, "recovery.reconnected", Map.of("instance", pointer));
                    debug.log("dungeon", player, "reconnected_instance", Map.of("instance", pointer));
                    fireTrigger(TriggerType.onReconnect, instance,
                            Map.of("player", String.valueOf(playerId)));
                }, () -> {
                });
            });
            return;
        }
        teleportPermit.accept(playerId);
        if (tempItems != null) {
            tempItems.removeAll(pointer, player);
        }
        snapshots.restoreOrigin(player, pointer, true).whenComplete((moved, error) -> {
            if (error != null || !Boolean.TRUE.equals(moved)) {
                debug.logRaw("dungeon", playerId, "orphan_restore_failed | instance=" + pointer);
                return;
            }
            snapshots.clearPointerAndSnapshot(playerId, pointer);
            dispatcher.runForEntity(plugin, player, () -> {
                if (!player.isOnline()) {
                    return;
                }
                messages.send(player, graceExpired ? "recovery.grace_expired" : "recovery.orphan_restored",
                        Map.of("instance", pointer));
                debug.log("dungeon", player, graceExpired ? "grace_expired" : "orphan_restored",
                        Map.of("instance", pointer));
            }, () -> {
            });
        });
    }

    public CompletableFuture<Boolean> onExit(Player player, String reason) {
        UUID playerId = player.getUniqueId();
        disconnectedAt.remove(playerId);
        String pointer = snapshots.pointerOf(playerId);
        if (pointer == null) {
            return CompletableFuture.completedFuture(false);
        }
        boolean rollbackInventory = true;
        BiFunction<String, UUID, Boolean> clear = stagingClear;
        if (clear != null && Boolean.TRUE.equals(clear.apply(pointer, playerId))) {
            messages.send(player, "drop.voided", Map.of());
        }
        if (tempItems != null) {
            tempItems.removeAll(pointer, player);
        }
        teleportPermit.accept(playerId);
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        snapshots.restoreOrigin(player, pointer, rollbackInventory).whenComplete((moved, error) -> {
            if (error != null || !Boolean.TRUE.equals(moved)) {
                debug.logRaw("dungeon", playerId, "exit_restore_failed | instance=" + pointer + " | reason=" + reason);
                done.complete(false);
                return;
            }
            snapshots.clearPointerAndSnapshot(playerId, pointer);
            done.complete(true);
            dispatcher.runForEntity(plugin, player, () -> {
                if (player.isOnline()) {
                    messages.send(player, "recovery.exited", Map.of(
                            "instance", pointer,
                            "reason", reason
                    ));
                }
            }, () -> {
            });
            debug.log("dungeon", player, "exit_restored", Map.of(
                    "instance", pointer,
                    "reason", reason
            ));
            if (audit != null) {
                audit.write("player", Map.of(
                        "event", "exit",
                        "player", String.valueOf(playerId),
                        "instance", pointer,
                        "reason", reason));
            }
            if (actionBridge != null) {
                actionBridge.dispatch("dungeon_exit", playerId, Map.of(
                        "instanceId", pointer,
                        "player", player.getName(),
                        "reason", reason
                ));
            }
            emaki.jiuwu.craft.dungeon.instance.EventFire.fire(
                    new emaki.jiuwu.craft.dungeon.api.event.DungeonExitEvent(
                            pointer,
                            registry.get(pointer) == null ? "" : registry.get(pointer).dungeonId(),
                            player.getName(), reason));
        });
        return done;
    }

    public CompletableFuture<Void> evacuate(DungeonInstance instance) {
        String instanceId = instance.instanceId();
        UUID partyId = instance.partyId();
        if (partyId == null) {
            return CompletableFuture.completedFuture(null);
        }
        var team = TeamAccess.byId(partyId);
        if (team.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        List<CompletableFuture<?>> pending = new ArrayList<>();
        for (UUID memberId : TeamAccess.memberIds(team)) {
            disconnectedAt.remove(memberId);
            Player member = Bukkit.getPlayer(memberId);
            if (member == null) {
                continue;
            }
            String pointer = snapshots.pointerOf(memberId);
            if (pointer == null || !pointer.equals(instanceId)) {
                continue;
            }
            boolean rollbackInventory = true;
            BiFunction<String, UUID, Boolean> clear = stagingClear;
            if (clear != null && Boolean.TRUE.equals(clear.apply(instanceId, memberId))) {
                messages.send(member, "drop.voided", Map.of());
            }
            if (tempItems != null) {
                tempItems.removeAll(instanceId, member);
            }
            teleportPermit.accept(memberId);
            pending.add(snapshots.restoreOrigin(member, instanceId, rollbackInventory).whenComplete((moved, error) -> {
                if (error != null || !Boolean.TRUE.equals(moved)) {
                    debug.logRaw("dungeon", memberId, "evacuate_restore_failed | instance=" + instanceId);
                    return;
                }
                snapshots.clearPointerAndSnapshot(memberId, instanceId);
                dispatcher.runForEntity(plugin, member, () -> {
                    if (!member.isOnline()) {
                        return;
                    }
                    messages.send(member, "recovery.evacuated", Map.of("instance", instanceId));
                    if (actionBridge != null) {
                        actionBridge.dispatch("dungeon_exit", memberId, Map.of(
                                "instanceId", instanceId,
                                "player", member.getName(),
                                "reason", "dispose"
                        ));
                    }
                }, () -> {
                });
            }));
        }
        return CompletableFuture.allOf(pending.toArray(new CompletableFuture[0]));
    }

    private boolean belongsTo(UUID playerId, DungeonInstance instance) {
        UUID partyId = instance.partyId();
        if (partyId == null) {
            return false;
        }
        var team = TeamAccess.byId(partyId);
        return !team.isEmpty() && TeamAccess.contains(team, playerId);
    }
}
