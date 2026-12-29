package emaki.jiuwu.craft.dungeon.exit;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.chat.ChatInputRequest;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.chat.ChatInputService;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceCoordinator;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceRegistry;
import emaki.jiuwu.craft.dungeon.recovery.RecoveryService;
import emaki.jiuwu.craft.dungeon.snapshot.SnapshotManager;
import emaki.jiuwu.craft.dungeon.team.TeamAccess;

import org.bukkit.plugin.Plugin;

public final class InstanceExitService {

    private static final List<String> CANCEL_KEYWORDS = List.of("取消", "cancel");

    private final Plugin plugin;
    private final EmakiScheduling dispatcher;
    private final MessageAccess messages;
    private final ChatInputService chatInput;
    private final RecoveryService recovery;
    private final SnapshotManager snapshots;
    private final InstanceCoordinator coordinator;
    private final InstanceRegistry registry;

    public InstanceExitService(Plugin plugin,
            EmakiScheduling dispatcher,
            MessageAccess messages,
            ChatInputService chatInput,
            RecoveryService recovery,
            SnapshotManager snapshots,
            InstanceCoordinator coordinator,
            InstanceRegistry registry) {
        this.plugin = plugin;
        this.dispatcher = dispatcher;
        this.messages = messages;
        this.chatInput = chatInput;
        this.recovery = recovery;
        this.snapshots = snapshots;
        this.coordinator = coordinator;
        this.registry = registry;
    }

    public void requestLeaveFromFlow(Player player, boolean needConfirm, String reason) {
        if (player == null) {
            return;
        }
        if (!needConfirm) {
            leave(player, reason);
            return;
        }
        String instanceId = snapshots.pointerOf(player.getUniqueId());
        if (instanceId == null) {
            messages.send(player, "command.leave.no_instance", Map.of());
            return;
        }
        messages.send(player, "command.leave.confirm_hint", Map.of());
        chatInput.await(new ChatInputRequest(plugin, player, 30L, CANCEL_KEYWORDS, result -> {
            if (!result.submitted() || !accepts(result.text())) {
                messages.send(player, "command.leave.aborted", Map.of());
                return;
            }
            leave(player, reason);
        }));
    }

    public boolean leave(Player player, String reason) {
        if (player == null) {
            return false;
        }
        UUID playerId = player.getUniqueId();
        String instanceId = snapshots.pointerOf(playerId);
        if (instanceId == null) {
            messages.send(player, "command.leave.no_instance", Map.of());
            return false;
        }
        awaitConfirmThenLeave(player, instanceId, reason);
        return true;
    }

    private void awaitConfirmThenLeave(Player player, String instanceId, String reason) {
        UUID playerId = player.getUniqueId();
        recovery.onExit(player, reason).whenComplete((restored, error) -> {
            DungeonInstance instance = registry.get(instanceId);
            if (instance == null) {
                return;
            }
            if (instance.flowRuntime() != null) {
                instance.flowRuntime().clearHintBossBar(playerId);
            }
            if (!Boolean.TRUE.equals(restored)) {
                return;
            }
            var team = TeamAccess.of(playerId);
            boolean soleMember = !team.isEmpty() && team.members().size() == 1;
            if (soleMember || noOnlineMemberInside(instance)) {
                dispatcher.runGlobal(plugin, () -> coordinator.dispose(instanceId, "all_left"));
            }
        });
    }

    private boolean accepts(String raw) {
        String input = Texts.lower(Texts.trim(raw));
        return "确认".equals(input) || "confirm".equals(input);
    }

    private boolean noOnlineMemberInside(DungeonInstance instance) {
        UUID partyId = instance.partyId();
        if (partyId == null) {
            return true;
        }
        var team = TeamAccess.byId(partyId);
        if (team.isEmpty()) {
            return true;
        }
        for (UUID memberId : TeamAccess.memberIds(team)) {
            if (plugin.getServer().getPlayer(memberId) == null) {
                continue;
            }
            if (instance.instanceId().equals(snapshots.pointerOf(memberId))) {
                return false;
            }
        }
        return true;
    }
}
