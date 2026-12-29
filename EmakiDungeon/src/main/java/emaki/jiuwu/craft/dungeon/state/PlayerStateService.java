package emaki.jiuwu.craft.dungeon.state;
import emaki.jiuwu.craft.corelib.api.condition.ConditionEvaluator;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.dungeon.action.ActionBridge;
import emaki.jiuwu.craft.dungeon.api.event.DungeonFailEvent;
import emaki.jiuwu.craft.dungeon.config.DungeonConfig;
import emaki.jiuwu.craft.dungeon.flow.ConditionDef;
import emaki.jiuwu.craft.dungeon.flow.ConditionEvaluator.EvalContext;
import emaki.jiuwu.craft.dungeon.flow.DeathFacts;
import emaki.jiuwu.craft.dungeon.flow.Facts;
import emaki.jiuwu.craft.dungeon.flow.PlayerStateHook;
import emaki.jiuwu.craft.dungeon.flow.FlowModules;
import emaki.jiuwu.craft.dungeon.flow.FlowPoint;
import emaki.jiuwu.craft.dungeon.flow.FlowRuntime;
import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;
import emaki.jiuwu.craft.dungeon.instance.InstanceState;
import emaki.jiuwu.craft.dungeon.instance.WorldCommand;
import emaki.jiuwu.craft.dungeon.instance.WorldCommandTarget;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceCoordinator;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceRegistry;
import emaki.jiuwu.craft.dungeon.team.TeamAccess;
import emaki.jiuwu.craft.dungeon.recovery.RecoveryService;
import emaki.jiuwu.craft.dungeon.script.ScriptRuntimeManager;
import emaki.jiuwu.craft.dungeon.settlement.SettlementService;
import emaki.jiuwu.craft.dungeon.trigger.TriggerType;
import emaki.jiuwu.craft.corelib.api.debug.FailureRecorder;

public final class PlayerStateService {

    private static final class LifeState {

        private final Map<UUID, Integer> lives = new ConcurrentHashMap<>();
        private volatile long deadline;
        private volatile boolean failed;
    }

    private final Plugin plugin;
    private final EmakiScheduling dispatcher;
    private final InstanceCoordinator coordinator;
    private final InstanceRegistry registry;
    private final RecoveryService recovery;
    private final MessageAccess messages;
    private final DebugLoggerAccess debug;
    private final Function<String, DungeonConfig> configOf;
    private final LanguageAccess languageLoader;
    private volatile ActionBridge actionBridge;
    private volatile ScriptRuntimeManager scriptManager;
    private volatile SettlementService settlement;

    public void bindScriptManager(ScriptRuntimeManager scriptManager) {
        this.scriptManager = scriptManager;
    }

    public void bindSettlement(SettlementService settlement) {
        this.settlement = settlement;
    }

    private void fireTrigger(TriggerType type,
            DungeonInstance instance, Map<String, String> context) {
        if (scriptManager != null && instance != null) {
            scriptManager.fireTrigger(type, instance.instanceId(), instance.dungeonId(), context);
        }
    }

    private final Map<String, LifeState> states = new ConcurrentHashMap<>();
    private final Map<UUID, String> spectators = new ConcurrentHashMap<>();
    private final Map<UUID, String> roaming = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> spectateTargets = new ConcurrentHashMap<>();
    private final Map<String, Set<Integer>> warnedMarks = new ConcurrentHashMap<>();

    private TaskToken tickTask = TaskToken.UNAVAILABLE;

    public PlayerStateService(Plugin plugin,
            EmakiScheduling dispatcher,
            InstanceCoordinator coordinator,
            InstanceRegistry registry,
            RecoveryService recovery,
            MessageAccess messages,
            DebugLoggerAccess debug,
            Function<String, DungeonConfig> configOf,
            LanguageAccess languageLoader) {
        this.plugin = plugin;
        this.dispatcher = dispatcher;
        this.coordinator = coordinator;
        this.registry = registry;
        this.recovery = recovery;
        this.messages = messages;
        this.debug = debug;
        this.configOf = configOf;
        this.languageLoader = languageLoader;
    }

    public void start() {
        tickTask = dispatcher.runGlobalTimer(plugin, this::tick, 20L, 20L);
    }

    public void bindActionBridge(ActionBridge actionBridge) {
        this.actionBridge = actionBridge;
    }

    public void shutdown() {
        tickTask.cancel();
        states.clear();
        spectators.clear();
        spectateTargets.clear();
        roaming.clear();
    }

    public void register(DungeonInstance instance) {
        DungeonConfig config = configOf.apply(instance.dungeonId());
        LifeState state = new LifeState();
        int respawnCount = config == null
                ? 3
                : config.respawnCounts().getOrDefault(instance.difficulty(), 3);
        long timeoutSeconds = config == null ? 1800L : config.timeoutSeconds();
        state.deadline = System.currentTimeMillis() + timeoutSeconds * 1000L;
        if (instance.partyId() != null) {
            for (UUID memberId : TeamAccess.memberIds(TeamAccess.byId(instance.partyId()))) {
                state.lives.put(memberId, respawnCount);
            }
        }
        states.put(instance.instanceId(), state);
        for (UUID playerId : List.copyOf(spectators.keySet())) {
            if (instance.instanceId().equals(spectators.get(playerId))) {
                forgetPlayer(playerId);
            }
        }
        if (instance.partyId() != null) {
            for (UUID memberId : TeamAccess.memberIds(TeamAccess.byId(instance.partyId()))) {
                forgetPlayer(memberId);
            }
        }
    }

    public void onPlayerDeath(DungeonInstance instance, PlayerStateHook.DeathContext context) {
        UUID playerId = context.playerId();
        LifeState state = states.get(instance.instanceId());
        if (state == null || state.failed) {
            return;
        }
        int remaining = state.lives.merge(playerId, -1, Integer::sum);
        if (remaining < 0) {
            state.lives.put(playerId, 0);
            remaining = 0;
        }
        FlowRuntime runtime = instance.flowRuntime();
        if (runtime != null) {
            runtime.setFact(Facts.PLAYER_STATE, "dead");
            runtime.setFact(Facts.REMAINING_LIVES, remaining);
            runtime.setFact(Facts.DEATH_CAUSE, context.cause());
            runtime.setFact(Facts.DEATH_KILLER, context.killer());
            runtime.setFact(Facts.DEATH_KILLER_TYPE, context.killerType());
            runtime.setFact(Facts.DEATH_KILLER_MOB_ID, context.killerMobId());
            runtime.setFact(Facts.DEATH_KILLER_SOURCE, context.killerSource());
        }
        debug.log("dungeon", (UUID) null, "player_died", Map.of(
                "player", String.valueOf(playerId),
                "instance", instance.instanceId(),
                "remaining", String.valueOf(remaining)
        ));
        Map<String, String> triggerContext = new LinkedHashMap<>();
        triggerContext.put("player", String.valueOf(playerId));
        triggerContext.put("remaining", String.valueOf(remaining));
        triggerContext.put(DeathFacts.CAUSE, context.cause());
        triggerContext.put(DeathFacts.KILLER, context.killer());
        triggerContext.put(DeathFacts.KILLER_TYPE, context.killerType());
        triggerContext.put(DeathFacts.KILLER_MOB_ID, context.killerMobId());
        triggerContext.put(DeathFacts.KILLER_SOURCE, context.killerSource());
        triggerContext.put(DeathFacts.X, context.x());
        triggerContext.put(DeathFacts.Y, context.y());
        triggerContext.put(DeathFacts.Z, context.z());
        triggerContext.put(DeathFacts.WORLD, context.world());
        triggerContext.put(DeathFacts.LAST_DAMAGE, context.lastDamage());
        fireTrigger(TriggerType.onDeath, instance, triggerContext);
        messages.warning(null, "player.died", Map.of(
                "player", String.valueOf(playerId),
                "remaining", String.valueOf(remaining)
        ));
        if (remaining <= 0) {
            toSpectator(instance, playerId);
        }
        maybeFail(instance, "all_dead");
    }

    public Location resolveRespawn(DungeonInstance instance, Player player) {
        World world = Bukkit.getWorld(instance.instanceId());
        if (world == null) {
            return null;
        }
        fireTrigger(TriggerType.onRespawn, instance,
                Map.of("player", String.valueOf(player.getUniqueId())));
        Map<String, String> reviveContext = new LinkedHashMap<>();
        reviveContext.put("player", String.valueOf(player.getUniqueId()));
        reviveContext.put("method", "respawn_point");
        fireTrigger(TriggerType.onPlayerRevive, instance, reviveContext);
        FlowRuntime runtime = instance.flowRuntime();
        if (runtime == null) {
            return world.getSpawnLocation();
        }
        String checkpoint = runtime.checkpointId();
        if (!checkpoint.isEmpty()) {
            for (FlowModules.CheckpointDef checkpointDef : runtime.definition().checkpoints().values()) {
                if (checkpointDef.recordId().equals(checkpoint) && checkpointDef.point() != null) {
                    return toLocation(world, checkpointDef.point());
                }
            }
        }
        FlowModules.RespawnPointDef respawnPoint = findRespawn(runtime, checkpoint, player.getUniqueId());
        if (respawnPoint != null && respawnPoint.point() != null) {
            return toLocation(world, respawnPoint.point());
        }
        if (runtime.definition().spawnPoint() != null
                && runtime.definition().spawnPoint().point() != null
                && conditionsActive(runtime, player.getUniqueId(),
                        runtime.definition().spawnPoint().conditions())) {
            return toLocation(world, runtime.definition().spawnPoint().point());
        }
        return world.getSpawnLocation();
    }

    private FlowModules.RespawnPointDef findRespawn(FlowRuntime runtime, String checkpointId, UUID playerId) {
        FlowModules.RespawnPointDef linked = null;
        for (FlowModules.RespawnPointDef respawnPoint : runtime.definition().respawnPoints().values()) {
            if (!conditionsActive(runtime, playerId, respawnPoint.conditions())) {
                continue;
            }
            if (!checkpointId.isEmpty() && checkpointId.equals(respawnPoint.checkpointId())) {
                return respawnPoint;
            }
            if (linked == null) {
                linked = respawnPoint;
            }
        }
        return linked;
    }

    private boolean conditionsActive(FlowRuntime runtime, UUID playerId, List<ConditionDef> conditions) {
        return runtime.adjudicator().evaluator().evaluateAll(conditions, "AND",
                new EvalContext(playerId, runtime.factsView()));
    }

    private static Location toLocation(World world, FlowPoint point) {
        return new Location(world, point.x(), point.y(), point.z(), point.yaw(), point.pitch());
    }

    private void toSpectator(DungeonInstance instance, UUID playerId) {
        if (spectators.putIfAbsent(playerId, instance.instanceId()) != null) {
            return;
        }
        roaming.remove(playerId);
        instance.commands().submit(new WorldCommand() {
            @Override
            public int blockCost() {
                return 0;
            }

            @Override
            public WorldCommandTarget target() {
                return WorldCommandTarget.ENTITY;
            }

            @Override
            public UUID entityId() {
                return playerId;
            }

            @Override
            public void execute() {
                Player player = Bukkit.getPlayer(playerId);
                if (player != null) {
                    player.setGameMode(GameMode.SPECTATOR);
                }
            }
        });
        Player player = Bukkit.getPlayer(playerId);
        if (player != null) {
            messages.send(player, "flow.spectator.entered", Map.of());
        }
    }

    public boolean isSpectator(UUID playerId) {
        return playerId != null && spectators.containsKey(playerId);
    }

    public boolean isSpectator(String instanceId, UUID playerId) {
        return instanceId != null && playerId != null && instanceId.equals(spectators.get(playerId));
    }

    public void setRoaming(UUID playerId, boolean value) {
        if (playerId == null) {
            return;
        }
        if (value) {
            String pointer = recovery.pointerOf(playerId);
            if (pointer == null) {
                roaming.remove(playerId);
                return;
            }
            roaming.put(playerId, pointer);
        } else {
            roaming.remove(playerId);
        }
    }

    public boolean isRoaming(UUID playerId) {
        return playerId != null && roaming.containsKey(playerId);
    }

    public void switchSpectateTarget(UUID playerId, boolean next) {
        dispatcher.runForEntity(plugin, Bukkit.getPlayer(playerId), () -> {
            Player spectator = Bukkit.getPlayer(playerId);
            if (spectator == null) {
                return;
            }
            String pointer = recovery.pointerOf(playerId);
            if (pointer == null || !isSpectator(pointer, playerId)) {
                return;
            }
            DungeonInstance instance = registry.get(pointer);
            World world = instance == null ? null : Bukkit.getWorld(pointer);
            if (world == null) {
                messages.send(spectator, "command.spectate.no_target", Map.of());
                return;
            }
            List<Player> candidates = new ArrayList<>();
            for (Player member : world.getPlayers()) {
                if (!isSpectator(pointer, member.getUniqueId())) {
                    candidates.add(member);
                }
            }
            if (candidates.isEmpty()) {
                messages.send(spectator, "command.spectate.no_target", Map.of());
                return;
            }
            candidates.sort(Comparator.<Player, String>comparing(member -> member.getUniqueId().toString()));
            int index = -1;
            Entity current = spectator.getSpectatorTarget();
            for (int i = 0; i < candidates.size(); i++) {
                if (candidates.get(i).equals(current)) {
                    index = i;
                    break;
                }
            }
            int size = candidates.size();
            int target = next ? (index + 1) % size : (index - 1 + size) % size;
            Player selected = candidates.get(target);
            try {
                spectator.setSpectatorTarget(selected);
            } catch (Throwable ignored) {
                return;
            }
            spectateTargets.put(playerId, selected.getUniqueId());
            messages.send(spectator, next ? "command.spectate.next" : "command.spectate.prev",
                    Map.of("target", selected.getName()));
        }, null);
    }

    public void maybeFail(DungeonInstance instance, String reason) {
        LifeState state = states.get(instance.instanceId());
        if (state == null || state.failed) {
            return;
        }
        var team = instance.partyId() == null ? null : TeamAccess.byId(instance.partyId());
        if (team == null || team.isEmpty()) {
            return;
        }
        boolean anyMemberInside = false;
        for (UUID memberId : TeamAccess.memberIds(team)) {
            Player member = Bukkit.getPlayer(memberId);
            if (member == null) {
                continue;
            }
            String pointer = recovery.pointerOf(memberId);
            if (instance.instanceId().equals(pointer)) {
                anyMemberInside = true;
                if (!isSpectator(instance.instanceId(), memberId)) {
                    return;
                }
            }
        }
        if (anyMemberInside) {
            fail(instance, reason);
        }
    }

    public void fail(DungeonInstance instance, String reason) {
        LifeState state = states.get(instance.instanceId());
        if (state == null) {
            return;
        }
        if (instance.state() == InstanceState.SETTLING) {
            return;
        }
        synchronized (state) {
            if (state.failed) {
                return;
            }
            state.failed = true;
        }
        debug.logRaw("dungeon", (UUID) null,
                "instance failed | instance=" + instance.instanceId() + " | reason=" + reason);
        if (actionBridge != null) {
            actionBridge.dispatch("dungeon_fail", null, Map.of(
                    "instanceId", instance.instanceId(),
                    "reason", reason
            ));
        }
        emaki.jiuwu.craft.dungeon.instance.EventFire.fire(
                new emaki.jiuwu.craft.dungeon.api.event.DungeonFailEvent(
                        instance.instanceId(), instance.dungeonId(),
                        mapFailReason(reason), reason));
        dispatcher.runGlobal(plugin, () -> {
            var team = instance.partyId() == null ? null : TeamAccess.byId(instance.partyId());
            if (team != null && !team.isEmpty()) {
                for (UUID memberId : TeamAccess.memberIds(team)) {
                    Player member = Bukkit.getPlayer(memberId);
                    if (member == null) {
                        continue;
                    }
                    if (instance.instanceId().equals(recovery.pointerOf(memberId))) {
                        messages.send(member, "flow.fail.returned", Map.of("reason", reason));
                    }
                }
            }
            if (settlement != null && settlement.beginFail(instance, reason)) {
                return;
            }
            List<CompletableFuture<?>> restorations = new ArrayList<>();
            if (team != null && !team.isEmpty()) {
                for (UUID memberId : TeamAccess.memberIds(team)) {
                    Player member = Bukkit.getPlayer(memberId);
                    if (member == null) {
                        continue;
                    }
                    if (instance.instanceId().equals(recovery.pointerOf(memberId))) {
                        restorations.add(recovery.onExit(member, "fail:" + reason));
                    }
                }
            }
            CompletableFuture.allOf(restorations.toArray(new CompletableFuture[0]))
                    .whenComplete((ignored, failure) -> dispatcher.runGlobal(plugin,
                            () -> coordinator.dispose(instance.instanceId(), "fail:" + reason)));
        });
    }

    private static DungeonFailEvent.Reason mapFailReason(
            String reason) {
        if (reason == null) {
            return DungeonFailEvent.Reason.OTHER;
        }
        return switch (reason) {
            case "all_dead" -> DungeonFailEvent.Reason.ALL_DEAD;
            case "timeout" -> DungeonFailEvent.Reason.TIMEOUT;
            case "crash" -> DungeonFailEvent.Reason.CRASH;
            case "scripted" -> DungeonFailEvent.Reason.SCRIPTED;
            default -> DungeonFailEvent.Reason.OTHER;
        };
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (DungeonInstance instance : registry.all()) {
            LifeState state = states.get(instance.instanceId());
            if (state == null || state.failed) {
                continue;
            }
            if (state.deadline > 0 && now > state.deadline) {
                fail(instance, "timeout");
                continue;
            }
            warnTimerMarks(instance, state, now);
            followSpectators(instance);
            maybeFail(instance, "all_dead");
        }
    }

    private void warnTimerMarks(DungeonInstance instance, LifeState state, long now) {
        if (state.deadline <= 0 || actionBridge == null) {
            return;
        }
        DungeonConfig config = configOf.apply(instance.dungeonId());
        if (config == null) {
            return;
        }
        long remainingSeconds = Math.max(0, (state.deadline - now) / 1000L);
        Set<Integer> warned = warnedMarks.computeIfAbsent(instance.instanceId(), key -> ConcurrentHashMap.newKeySet());
        int shortestMark = Integer.MAX_VALUE;
        for (int mark : config.timerMessages()) {
            if (mark < shortestMark) {
                shortestMark = mark;
            }
        }
        for (int mark : config.timerMessages()) {
            if (remainingSeconds > mark || warned.contains(mark)) {
                continue;
            }
            warned.add(mark);
            String template = languageLoader.getMessage("flow.timer.warning");
            if (template == null || template.isBlank()) {
                template = "剩余 %seconds% 秒";
            } else {
                template = template.replace("<seconds>", "%seconds%");
            }
            String text = Texts.formatTemplate(
                    template,
                    Map.of("seconds", String.valueOf(mark)));
            actionBridge.sendToWorld(instance.instanceId(), text);
            debug.logRaw("dungeon", (UUID) null,
                    "timer mark | instance=" + instance.instanceId() + " | seconds=" + mark);
            fireTrigger(TriggerType.onTimerMark, instance,
                    Map.of("seconds", String.valueOf(mark)));
            if (mark == shortestMark) {
                fireTrigger(TriggerType.onTimeoutWarn, instance,
                        Map.of("seconds", String.valueOf(mark)));
            }
        }
    }

    private void followSpectators(DungeonInstance instance) {
        World world = Bukkit.getWorld(instance.instanceId());
        if (world == null) {
            return;
        }
        String instanceId = instance.instanceId();
        Player target = null;
        for (Player member : world.getPlayers()) {
            if (!isSpectator(instanceId, member.getUniqueId())) {
                target = member;
                break;
            }
        }
        if (target == null) {
            return;
        }
        for (Player member : world.getPlayers()) {
            if (!isSpectator(instanceId, member.getUniqueId())
                    || member.getGameMode() != GameMode.SPECTATOR) {
                continue;
            }
            UUID lockedId = spectateTargets.get(member.getUniqueId());
            if (lockedId != null) {
                Player locked = Bukkit.getPlayer(lockedId);
                if (locked != null && world.equals(locked.getWorld())
                        && !isSpectator(instanceId, lockedId)) {
                    try {
                        if (member.getSpectatorTarget() != locked) {
                            member.setSpectatorTarget(locked);
                        }
                    } catch (Throwable ignored) {
                        FailureRecorder.recordIgnoredFailure("EmakiDungeon", "PlayerStateService.java#1", ignored);
                    }
                    continue;
                }
                spectateTargets.remove(member.getUniqueId());
            }
            try {
                if (member.getSpectatorTarget() != target) {
                    member.setSpectatorTarget(target);
                }
            } catch (Throwable ignored) {
                FailureRecorder.recordIgnoredFailure("EmakiDungeon", "PlayerStateService.java#2", ignored);
            }
        }
    }

    public void removeInstance(String instanceId) {
        if (instanceId == null) {
            return;
        }
        states.remove(instanceId);
        warnedMarks.remove(instanceId);
        List<UUID> cleared = new ArrayList<>();
        for (Map.Entry<UUID, String> entry : spectators.entrySet()) {
            if (instanceId.equals(entry.getValue())) {
                cleared.add(entry.getKey());
            }
        }
        for (Map.Entry<UUID, String> entry : roaming.entrySet()) {
            if (instanceId.equals(entry.getValue())) {
                cleared.add(entry.getKey());
            }
        }
        for (UUID playerId : cleared) {
            forgetPlayer(playerId);
        }
    }

    public void forgetPlayer(UUID playerId) {
        if (playerId != null) {
            spectators.remove(playerId);
            spectateTargets.remove(playerId);
            roaming.remove(playerId);
        }
    }

    public int remainingLives(String instanceId, UUID playerId) {
        if (instanceId == null || playerId == null) {
            return -1;
        }
        LifeState state = states.get(instanceId);
        if (state == null) {
            return -1;
        }
        Integer lives = state.lives.get(playerId);
        return lives == null ? -1 : lives;
    }
}
