package emaki.jiuwu.craft.dungeon.flow;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.gui.SoundParser;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.dungeon.flow.ConditionEvaluator.EvalContext;
import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;
import emaki.jiuwu.craft.dungeon.instance.EventIngress.IngressEvent;
import emaki.jiuwu.craft.dungeon.instance.WorldCommand;
import emaki.jiuwu.craft.dungeon.instance.WorldCommandTarget;
import emaki.jiuwu.craft.dungeon.script.TriggerSink;
import emaki.jiuwu.craft.dungeon.score.ScoreStats;
import emaki.jiuwu.craft.dungeon.score.ScoreTracker;
import emaki.jiuwu.craft.dungeon.trigger.TriggerType;
import emaki.jiuwu.craft.corelib.api.debug.FailureRecorder;
import java.time.Duration;
import java.util.LinkedHashMap;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Sound;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

final class FlowRuntimeDelegate {

    private static final long DESPAWN_WINDOW_MS = 200L;
    private static final int DESPAWN_PRUNE_THRESHOLD = 256;

    private final FlowRuntime ownerRef;

    FlowRuntimeDelegate(FlowRuntime ownerRef) {
        this.ownerRef = ownerRef;
    }

    void bindControllers(FlowControllers controllers) {
        ownerRef.controllers = controllers;
    }

    void bindStateHook(PlayerStateHook stateHook) {
        ownerRef.stateHook = stateHook;
    }

    void bindScript(TriggerSink scriptSink) {
        ownerRef.scriptSink = scriptSink;
    }

    void setScriptTakeover(boolean scriptTakeover) {
        ownerRef.scriptTakeover = scriptTakeover;
    }

    void bindDebug(DebugLoggerAccess debug) {
        ownerRef.debug = debug;
    }

    void bindScore(ScoreTracker score) {
        ownerRef.score = score;
    }

    void anchor(String message) {
        DebugLoggerAccess logger = ownerRef.debug;
        if (logger != null) {
            logger.logRaw("dungeon", (UUID) null, message);
        }
    }

    long instanceGeneration() {
        return ownerRef.generation.get();
    }

    boolean isCurrentGeneration(long expected) {
        return ownerRef.running && ownerRef.generation.get() == expected;
    }

    void shutdown() {
        try {
            ownerRef.restoreWorldRules();
        } finally {
            ownerRef.running = false;
            ownerRef.generation.incrementAndGet();
            for (TaskToken token : ownerRef.scheduledTasks) {
                if (!token.cancelled()) {
                    token.cancel();
                }
            }
            ownerRef.scheduledTasks.clear();
            for (Map.Entry<UUID, BossBar> entry : ownerRef.hintBossBars.entrySet()) {
                Player player = Bukkit.getPlayer(entry.getKey());
                if (player != null) {
                    player.hideBossBar(entry.getValue());
                }
            }
            ownerRef.hintBossBars.clear();
        }
    }

    void clearHint(UUID playerId) {
        BossBar bar = ownerRef.hintBossBars.remove(playerId);
        if (bar == null) {
            return;
        }
        Player player = Bukkit.getPlayer(playerId);
        if (player != null) {
            player.hideBossBar(bar);
        }
    }

    boolean schedule(Supplier<TaskToken> action, String description) {
        if (!ownerRef.running) {
            return false;
        }
        TaskToken token;
        try {
            token = action.get();
        } catch (RuntimeException exception) {
            DebugLoggerAccess logger = ownerRef.debug;
            if (logger != null) {
                logger.logRaw("dungeon", (UUID) null, "调度失败 | instance=" + ownerRef.instance.instanceId()
                        + " | task=" + description + " | error=" + exception.getMessage());
            }
            return false;
        }
        if (token == null || token.cancelled()) {
            return false;
        }
        ownerRef.scheduledTasks.add(token);
        return true;
    }

    boolean scheduleGlobal(long delayTicks, String description, Runnable task) {
        long expected = ownerRef.generation.get();
        return ownerRef.schedule(() -> ownerRef.dispatcher.runGlobalLater(ownerRef.plugin, () -> {
            if (!ownerRef.isCurrentGeneration(expected)) {
                ownerRef.anchor("scheduled task discarded | instance=" + ownerRef.instance.instanceId()
                        + " | task=" + description + " | reason=实例代际已失效");
                return;
            }
            task.run();
        }, delayTicks), description);
    }

    boolean isScriptTakeover() {
        return ownerRef.scriptTakeover;
    }

    void fireTrigger(TriggerType type, Map<String, String> context) {
        TriggerSink sink = ownerRef.scriptSink;
        if (sink != null) {
            sink.fire(type, ownerRef.instance.instanceId(), ownerRef.instance.dungeonId(), context);
        }
    }

    Map<String, String> playerCtx(UUID playerId, String key, String value) {
        Map<String, String> context = new LinkedHashMap<>();
        if (playerId != null) {
            context.put("player", playerId.toString());
        }
        if (key != null && value != null) {
            context.put(key, value);
        }
        return context;
    }

    FlowDefinition definition() {
        return ownerRef.definition;
    }

    Adjudicator adjudicator() {
        return ownerRef.adjudicator;
    }

    DungeonInstance instance() {
        return ownerRef.instance;
    }

    void setFact(String key, Object value) {
        if (value == null) {
            ownerRef.facts.remove(key);
        } else {
            ownerRef.facts.put(key, value);
        }
    }

    Object fact(String key) {
        return ownerRef.facts.get(key);
    }

    Map<String, Object> factsView() {
        return Map.copyOf(ownerRef.facts);
    }

    int openedGateCount() {
        return ownerRef.openedGates.size();
    }

    int triggeredSpawnCount() {
        return ownerRef.triggeredSpawns.size();
    }

    int factInt(String key, int fallback) {
        Object value = ownerRef.facts.get(key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        return value == null ? fallback : Integer.parseInt(String.valueOf(value));
    }

    boolean factFlag(String key) {
        return Boolean.TRUE.equals(ownerRef.facts.get(key));
    }

    boolean isGateOpened(String gateId) {
        return ownerRef.openedGates.contains(gateId);
    }

    boolean hasTriggeredSpawn(String spawnId) {
        return ownerRef.triggeredSpawns.contains(spawnId);
    }

    void markSpawnTriggered(String spawnId) {
        ownerRef.triggeredSpawns.add(spawnId);
    }

    int currentRoomOrder() {
        return ownerRef.currentRoomOrder;
    }

    String checkpointId() {
        return ownerRef.checkpointId;
    }

    void onChestOpen(IngressEvent event) {
        FlowModules.RewardDef reward = ownerRef.definition.rewards().get(event.sourceId());
        if (reward == null || !reward.head().enabled()) {
            return;
        }
        UUID playerId = EventIngressKeys.player(event.payload());
        EvalContext context = new EvalContext(playerId, event.payload());
        if (!ownerRef.adjudicator.adjudicate(reward.head(), reward.conditions(), context, playerId).allowed()) {
            return;
        }
        ownerRef.fireTrigger(TriggerType.onChestOpen,
                playerCtx(playerId, "chestId", event.sourceId()));
        if (ownerRef.controllers != null) {
            ownerRef.controllers.handleRewardOpen(ownerRef, event.sourceId(), playerId);
        }
    }

    void handleRoomZone(String roomId, UUID playerId, Map<String, Object> payload) {
        if (ownerRef.scriptTakeover) {
            return;
        }
        for (FlowModules.RoomDef room : ownerRef.definition.rooms()) {
            if (!room.id().equals(roomId)) {
                continue;
            }
            boolean entered = Boolean.TRUE.equals(payload.get(Facts.REGION_ENTERED));
            if (!entered) {
                return;
            }
            if (!ownerRef.adjudicator.evaluator().evaluateAll(room.conditions(), "AND",
                    new EvalContext(playerId, payload))) {
                return;
            }
            if (ownerRef.currentRoomOrder == Integer.MIN_VALUE) {
                ownerRef.currentRoomOrder = room.order();
                ownerRef.notifyRoomEntered(room.id(), playerId);
                return;
            }
            if (room.order() == ownerRef.currentRoomOrder + 1) {
                String previousRoomId = ownerRef.currentRoomId();
                ownerRef.currentRoomOrder = room.order();
                ownerRef.notifyRoomEntered(room.id(), playerId);
                ownerRef.syncStragglers(previousRoomId, playerId);
            }
            return;
        }
    }

    String currentRoomId() {
        for (FlowModules.RoomDef room : ownerRef.definition.rooms()) {
            if (room.order() == ownerRef.currentRoomOrder) {
                return room.id();
            }
        }
        return "";
    }

    void notifyRoomEntered(String roomId, UUID playerId) {
        ownerRef.recordFlowEvent("room_enter", "room=" + roomId);
        if (ownerRef.controllers != null) {
            ownerRef.controllers.handleRoomEntered(ownerRef, roomId, playerId);
        }
        ownerRef.fireTrigger(TriggerType.onRoomEnter, playerCtx(playerId, "roomId", roomId));
    }

    void scriptEnterRoom(String roomId) {
        FlowModules.RoomDef target = null;
        for (FlowModules.RoomDef room : ownerRef.definition.rooms()) {
            if (room.id().equals(roomId)) {
                target = room;
                break;
            }
        }
        if (target == null || target.region() == null) {
            return;
        }
        String previousRoomId = ownerRef.currentRoomId();
        ownerRef.currentRoomOrder = target.order();
        ownerRef.notifyRoomEntered(target.id(), null);
        if (previousRoomId.isEmpty()) {
            return;
        }
        FlowModules.RoomDef previousRoom = null;
        for (FlowModules.RoomDef room : ownerRef.definition.rooms()) {
            if (room.id().equals(previousRoomId)) {
                previousRoom = room;
                break;
            }
        }
        if (previousRoom == null || previousRoom.region() == null) {
            return;
        }
        World world = Bukkit.getWorld(ownerRef.instance.instanceId());
        if (world == null) {
            return;
        }
        UUID anchor = null;
        for (Player member : world.getPlayers()) {
            Location location = member.getLocation();
            if (target.region().contains(location.getX(), location.getY(), location.getZ())) {
                anchor = member.getUniqueId();
                break;
            }
        }
        if (anchor != null) {
            ownerRef.syncStragglers(previousRoomId, anchor);
        }
    }

    void scriptHint(String text, String channel) {
        ownerRef.submitHint(null, text, channel == null || channel.isBlank() ? "message" : channel);
    }

    void scriptHintNow(String text, String channel) {
        String normalized = channel == null || channel.isBlank()
                ? "message" : channel.trim().toLowerCase(Locale.ROOT);
        Component component = MiniMessages.parse(text);
        List<UUID> audience = audienceOf(null);
        if (audience.isEmpty()) {
            audience = ownerRef.liveAudience;
        }
        for (UUID memberId : audience) {
            Player player = Bukkit.getPlayer(memberId);
            if (player == null) {
                continue;
            }
            ownerRef.dispatcher.runForEntity(ownerRef.plugin, player,
                    () -> showHint(player, component, normalized), null);
        }
    }

    void onRange(IngressEvent event) {
        String spawnId = event.sourceId();
        FlowModules.SpawnPointModuleDef spawnPoint = ownerRef.definition.spawnPoints().get(spawnId);
        if (spawnPoint == null || !spawnPoint.head().enabled()) {
            return;
        }
        if (WaveController.isBossForm(spawnPoint)) {
            return;
        }
        if (spawnPoint.trigger().once() && ownerRef.hasTriggeredSpawn(spawnId)) {
            return;
        }
        int playersInRange = event.payload().get(Facts.RANGE_PLAYERS) instanceof Number number
                ? number.intValue() : 0;
        if (playersInRange < spawnPoint.trigger().minPlayers()) {
            return;
        }
        UUID playerId = EventIngressKeys.player(event.payload());
        EvalContext context = new EvalContext(playerId, event.payload());
        if (!ownerRef.adjudicator.adjudicate(spawnPoint.head(), spawnPoint.conditions(), context, playerId).allowed()) {
            return;
        }
        ownerRef.markSpawnTriggered(spawnId);
        ownerRef.recordFlowEvent("spawn_wave", "spawn=" + spawnId);
        if (ownerRef.controllers != null && !spawnPoint.waves().isEmpty()) {
            ownerRef.controllers.spawnWave(ownerRef, spawnId, 0, playerId);
        }
    }

    void onBlockClick(IngressEvent event) {
        FlowModules.BlockInteractionDef interaction = ownerRef.definition.blockInteractions().get(event.sourceId());
        if (interaction == null || !interaction.head().enabled()) {
            return;
        }
        UUID playerId = EventIngressKeys.player(event.payload());
        EvalContext context = new EvalContext(playerId, event.payload());
        if (!ownerRef.adjudicator.adjudicate(interaction.head(), interaction.conditions(), context, playerId).allowed()) {
            return;
        }
        ownerRef.fireTrigger(TriggerType.onBlockInteract,
                playerCtx(playerId, "blockId", event.sourceId()));
        ownerRef.executeActions(interaction.actions(), context, playerId);
    }

    void onItemInteract(IngressEvent event) {
        FlowModules.ItemInteractionDef interaction = ownerRef.definition.itemInteractions().get(event.sourceId());
        if (interaction == null || !interaction.head().enabled()) {
            return;
        }
        UUID playerId = EventIngressKeys.player(event.payload());
        EvalContext context = new EvalContext(playerId, event.payload());
        if (!ownerRef.adjudicator.adjudicate(interaction.head(), interaction.conditions(), context, playerId).allowed()) {
            return;
        }
        ownerRef.executeActions(interaction.actions(), context, playerId);
    }

    MobOrigin mobOriginOf(UUID entityId) {
        if (ownerRef.controllers == null) {
            return null;
        }
        return ownerRef.controllers.mobOriginOf(entityId);
    }

    void onMobDeath(IngressEvent event) {
        Object raw = event.payload().get(EventIngressKeys.KEY_MOB_DEATH);
        if (!(raw instanceof MobDeathReport report)) {
            return;
        }
        ownerRef.setFact(Facts.MOB_DEATH_ID, report.mobId());
        ownerRef.setFact(Facts.MOB_DEATH_SOURCE, report.source());
        ownerRef.setFact(Facts.MOB_DEATH_TYPE, report.mobType());
        ownerRef.setFact(Facts.MOB_DEATH_IS_BOSS, report.boss());
        Map<String, String> context = new LinkedHashMap<>();
        context.put("mobId", report.mobId());
        context.put("source", report.source());
        context.put("mobType", report.mobType());
        context.put("mobName", report.mobName());
        context.put("level", report.level());
        context.put("killer", report.killerId() == null ? "" : report.killerId().toString());
        context.put("killerType", report.killerType());
        context.put("isBoss", String.valueOf(report.boss()));
        context.put("spawnId", report.spawnId());
        context.put("wave", report.wave());
        context.put("x", report.x());
        context.put("y", report.y());
        context.put("z", report.z());
        context.put("drops", report.drops());
        ownerRef.fireTrigger(TriggerType.onMobDeath, context);
        ownerRef.fireMobDespawn(report.entityId(), report.mobId(), report.source(), "death");
        handleKillStreak(report);
        ownerRef.evaluateGates(EventIngressKeys.player(event.payload()));
    }

    void handleKillStreak(MobDeathReport report) {
        UUID killerId = report.killerId();
        if (killerId == null || !"PLAYER".equalsIgnoreCase(report.killerType())
                || ownerRef.definition.killStreaks().isEmpty()) {
            return;
        }
        for (Map.Entry<String, FlowModules.KillStreakDef> entry : ownerRef.definition.killStreaks().entrySet()) {
            FlowModules.KillStreakDef def = entry.getValue();
            if (!def.head().enabled()) {
                continue;
            }
            if (!def.target().isBlank() && !FlowRuntime.matchesMob(def.target(), report.mobId())) {
                continue;
            }
            EvalContext context = new EvalContext(killerId, ownerRef.factsView());
            if (!ownerRef.adjudicator.evaluator().evaluateAll(def.conditions(), "AND", context)) {
                continue;
            }
            Map<UUID, FlowRuntime.StreakState> streaks = ownerRef.killStreaks
                    .computeIfAbsent(entry.getKey(), key -> new ConcurrentHashMap<>());
            FlowRuntime.StreakState state = streaks.computeIfAbsent(killerId,
                    key -> new FlowRuntime.StreakState());
            int current;
            boolean reached;
            synchronized (state) {
                state.count++;
                state.at = System.currentTimeMillis();
                current = state.count;
                reached = current >= Math.max(1, def.count());
                if (reached) {
                    state.count = 0;
                }
            }
            ownerRef.setFact(Facts.killStreak(entry.getKey(), killerId), reached ? 0 : current);
            if (!reached) {
                continue;
            }
            ownerRef.setFact(Facts.killStreakReached(entry.getKey()), def.count());
            ownerRef.executeActions(def.actions(), context, killerId);
            Map<String, String> streakContext = new LinkedHashMap<>();
            streakContext.put("player", killerId.toString());
            streakContext.put("moduleId", entry.getKey());
            streakContext.put("count", String.valueOf(def.count()));
            streakContext.put("mobId", report.mobId());
            ownerRef.fireTrigger(TriggerType.onKillStreak, streakContext);
        }
    }

    void onEntityDeath(IngressEvent event) {
        Map<String, Object> payload = event.payload();
        String mobId = text(payload, EventIngressKeys.KEY_MOB_ID);
        String mobType = text(payload, "mob");
        if (!mobType.isEmpty()) {
            String key = Facts.killCount(mobType);
            ownerRef.setFact(key, factInt(key, 0) + 1);
        }
        if (!mobId.isEmpty() && !mobId.equalsIgnoreCase(mobType)) {
            String key = Facts.killCount(mobId);
            ownerRef.setFact(key, factInt(key, 0) + 1);
        }
        if (ownerRef.controllers != null) {
            ownerRef.controllers.handleMobDeath(ownerRef, EventIngressKeys.entity(payload));
        }
        ownerRef.evaluateKillTargets(mobId, mobType, EventIngressKeys.player(payload));
        ownerRef.evaluateGates(EventIngressKeys.player(payload));
    }

    void evaluateKillTargets(String mobId, String mobType, UUID playerId) {
        if (mobId.isEmpty() && mobType.isEmpty()) {
            return;
        }
        EvalContext context = new EvalContext(playerId, ownerRef.facts);
        for (Map.Entry<String, FlowModules.KillTargetDef> entry : ownerRef.definition.killTargets().entrySet()) {
            FlowModules.KillTargetDef killTarget = entry.getValue();
            if (!killTarget.head().enabled()) {
                continue;
            }
            String target = killTarget.target();
            if (target == null || target.isBlank()) {
                continue;
            }
            if (!FlowRuntime.matchesMob(target, mobId) && !FlowRuntime.matchesMob(target, mobType)) {
                continue;
            }
            int count = Facts.killCount(ownerRef.facts, target);
            if (count < killTarget.count()) {
                continue;
            }
            if (!ownerRef.triggeredSpawns.add("kill_target:" + entry.getKey())) {
                continue;
            }
            if (ownerRef.adjudicator.adjudicate(killTarget.head(), killTarget.conditions(), context, playerId).allowed()) {
                ownerRef.fireTrigger(TriggerType.onKillCount, playerCtx(playerId, "count",
                        String.valueOf(count)));
                ownerRef.executeActions(killTarget.actions(), context, playerId);
            }
        }
    }

    void onActivate(IngressEvent event) {
        FlowModules.MechanismDef mechanism = ownerRef.definition.mechanisms().get(event.sourceId());
        if (mechanism == null || !mechanism.head().enabled()) {
            return;
        }
        UUID playerId = EventIngressKeys.player(event.payload());
        EvalContext context = new EvalContext(playerId, event.payload());
        if (!ownerRef.adjudicator.adjudicate(mechanism.head(), mechanism.conditions(), context, playerId).allowed()) {
            return;
        }
        ownerRef.fireTrigger(TriggerType.onBlockActivate,
                playerCtx(playerId, "mechanismId", event.sourceId()));
        for (FlowModules.BlockStateTarget target : mechanism.targets()) {
            ownerRef.submitSetBlock(playerId, target);
        }
    }

    void onRedstone(IngressEvent event) {
        FlowModules.MechanismDef mechanism = ownerRef.definition.mechanisms().get(event.sourceId());
        if (mechanism == null || !mechanism.head().enabled()) {
            return;
        }
        UUID playerId = EventIngressKeys.player(event.payload());
        EvalContext context = new EvalContext(playerId, event.payload());
        if (!ownerRef.adjudicator.adjudicate(mechanism.head(), mechanism.conditions(), context, playerId).allowed()) {
            return;
        }
        ownerRef.fireTrigger(TriggerType.onRedstoneSignal,
                playerCtx(playerId, "mechanismId", event.sourceId()));
        for (FlowModules.BlockStateTarget target : mechanism.targets()) {
            ownerRef.submitSetBlock(playerId, target);
        }
    }

    void evaluateGates(UUID playerId) {
        EvalContext context = new EvalContext(playerId, ownerRef.facts);
        for (FlowModules.GateDef gate : ownerRef.definition.gates().values()) {
            if (!gate.head().enabled() || ownerRef.isGateOpened(gate.gateId())) {
                continue;
            }
            if (!ownerRef.adjudicator.evaluator().evaluateAll(gate.conditions(), gate.logic(), context)) {
                continue;
            }
            if (ownerRef.adjudicator.counter().check(gate.head(), playerId) != TriggerCounter.ExhaustedTier.NONE) {
                continue;
            }
            ownerRef.openedGates.add(gate.gateId());
            ownerRef.recordFlowEvent("gate_open", "gate=" + gate.gateId());
            if (ownerRef.controllers != null) {
                ownerRef.controllers.openGate(ownerRef, gate.gateId(), playerId);
            }
        }
        if (ownerRef.controllers != null) {
            ownerRef.controllers.syncBossPoints(ownerRef);
        }
    }

    void executeActions(List<FlowActionDef> actions, EvalContext context, UUID playerId) {
        for (FlowActionDef action : actions) {
            ownerRef.executeAction(action, context, playerId);
        }
    }

    void applyEffectSpecs(Player player, List<String> effects) {
        for (String raw : effects) {
            String[] parts = raw.split(":");
            if (parts.length == 0 || parts[0].isBlank()) {
                continue;
            }
            try {
                PotionEffectType type = Registry.MOB_EFFECT.get(
                        NamespacedKey.fromString(parts[0].toLowerCase(Locale.ROOT)));
                if (type == null) {
                    continue;
                }
                int amplifier = parts.length > 1 ? FlowRuntimeSupport.parseSafe(parts[1], 0) : 0;
                int duration = parts.length > 2 ? FlowRuntimeSupport.parseSafe(parts[2], 100) : 100;
                boolean clear = "clear".equalsIgnoreCase(parts[0]);
                if (clear) {
                    player.removePotionEffect(type);
                } else {
                    player.addPotionEffect(new PotionEffect(
                            type, duration, amplifier, true, true));
                }
            } catch (IllegalArgumentException ignored) {
                FailureRecorder.recordIgnoredFailure("EmakiDungeon", "FlowRuntime.java#1", ignored);
            }
        }
    }

    void removeEffectSpecs(Player player, List<String> effects) {
        for (String raw : effects) {
            String[] parts = raw.split(":");
            if (parts.length == 0 || parts[0].isBlank()) {
                continue;
            }
            NamespacedKey key = NamespacedKey.fromString(parts[0].toLowerCase(Locale.ROOT));
            if (key == null) {
                continue;
            }
            PotionEffectType type = Registry.MOB_EFFECT.get(key);
            if (type != null) {
                player.removePotionEffect(type);
            }
        }
    }

    void showHint(Player player, Component component, String channel) {
        String normalized = channel == null || channel.isBlank()
                ? "message" : channel.trim().toLowerCase(Locale.ROOT);
        switch (normalized) {
            case "title" -> player.showTitle(Title.title(
                    component, Component.empty(),
                    Title.Times.times(
                    Duration.ofMillis(100),
                    Duration.ofMillis(600),
                    Duration.ofMillis(100))));
            case "actionbar" -> player.sendActionBar(component);
            case "bossbar" -> showBossBar(player, component);
            case "message" -> player.sendMessage(component);
            default -> player.sendMessage(component);
        }
    }

    void showBossBar(Player player, Component component) {
        UUID playerId = player.getUniqueId();
        BossBar previous = ownerRef.hintBossBars.remove(playerId);
        if (previous != null) {
            player.hideBossBar(previous);
        }
        BossBar bar = BossBar.bossBar(component, 1.0F, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
        player.showBossBar(bar);
        ownerRef.hintBossBars.put(playerId, bar);
        ownerRef.scheduleGlobal(100L, "提示 Boss 栏移除", () -> {
            BossBar current = ownerRef.hintBossBars.remove(playerId);
            if (current == null) {
                return;
            }
            Player target = Bukkit.getPlayer(playerId);
            if (target != null) {
                target.hideBossBar(current);
            }
        });
    }

    List<UUID> audienceOf(UUID playerId) {
        if (playerId != null) {
            return List.of(playerId);
        }
        World world = Bukkit.getWorld(ownerRef.instance.instanceId());
        if (world == null) {
            return List.of();
        }
        List<UUID> audience = new ArrayList<>();
        for (Player player : world.getPlayers()) {
            audience.add(player.getUniqueId());
        }
        if (!audience.isEmpty()) {
            ownerRef.liveAudience = List.copyOf(audience);
        }
        return audience;
    }

    String replacePlayer(String commandLine, UUID playerId) {
        if (playerId == null) {
            return commandLine;
        }
        Player player = Bukkit.getPlayer(playerId);
        String name = player == null ? "" : player.getName();
        return commandLine.replace("%player%", name);
    }

    private static String text(Map<String, Object> payload, String key) {
        Object value = payload == null ? null : payload.get(key);
        return value == null ? "" : String.valueOf(value);
    }

    private static double number(Map<String, Object> payload, String key, double fallback) {
        Object value = payload == null ? null : payload.get(key);
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return value == null ? fallback : Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private static String whole(double value) {
        return String.valueOf(Math.round(value));
    }

    void onPlayerDamage(IngressEvent event) {
        Map<String, Object> payload = event.payload();
        UUID victimId = EventIngressKeys.player(payload);
        ownerRef.setFact(Facts.DAMAGE_TAKEN_RECENT,
                number(payload, EventIngressKeys.KEY_DAMAGE, 0.0D));
        Map<String, String> context = new LinkedHashMap<>();
        context.put("attacker", text(payload, EventIngressKeys.KEY_ATTACKER));
        context.put("victim", victimId == null ? "" : victimId.toString());
        context.put("damage", text(payload, EventIngressKeys.KEY_DAMAGE));
        context.put("cause", text(payload, EventIngressKeys.KEY_CAUSE));
        context.put("isCritical", text(payload, EventIngressKeys.KEY_CRITICAL));
        context.put("isBlocked", text(payload, EventIngressKeys.KEY_BLOCKED));
        ownerRef.fireTrigger(TriggerType.onPlayerDamage, context);
        ownerRef.evaluateLowHealth(victimId,
                number(payload, EventIngressKeys.KEY_HEALTH_PERCENT, 100.0D));
    }

    void onPlayerHeal(IngressEvent event) {
        Map<String, Object> payload = event.payload();
        UUID targetId = EventIngressKeys.player(payload);
        Map<String, String> context = new LinkedHashMap<>();
        context.put("healer", text(payload, EventIngressKeys.KEY_HEALER));
        context.put("target", targetId == null ? "" : targetId.toString());
        context.put("amount", text(payload, EventIngressKeys.KEY_AMOUNT));
        context.put("cause", text(payload, EventIngressKeys.KEY_CAUSE));
        ownerRef.fireTrigger(TriggerType.onPlayerHeal, context);
        ownerRef.evaluateLowHealth(targetId,
                number(payload, EventIngressKeys.KEY_HEALTH_PERCENT, 100.0D));
    }

    void onMobDamage(IngressEvent event) {
        Map<String, Object> payload = event.payload();
        Map<String, String> context = new LinkedHashMap<>();
        context.put("attacker", text(payload, EventIngressKeys.KEY_ATTACKER));
        context.put("victimMobId", text(payload, EventIngressKeys.KEY_MOB_ID));
        context.put("damage", text(payload, EventIngressKeys.KEY_DAMAGE));
        context.put("remainingHealth", text(payload, EventIngressKeys.KEY_REMAINING_HEALTH));
        ownerRef.fireTrigger(TriggerType.onMobDamage, context);
    }

    void onMobDespawn(IngressEvent event) {
        Map<String, Object> payload = event.payload();
        ownerRef.fireMobDespawn(EventIngressKeys.entity(payload),
                text(payload, EventIngressKeys.KEY_MOB_ID),
                text(payload, EventIngressKeys.KEY_SOURCE),
                text(payload, EventIngressKeys.KEY_REASON));
    }

    void fireMobDespawn(UUID entityId, String mobId, String source, String reason) {
        if (entityId != null) {
            long now = System.currentTimeMillis();
            Long previous = ownerRef.despawnSeen.get(entityId);
            if (previous != null && now - previous <= DESPAWN_WINDOW_MS) {
                return;
            }
            ownerRef.despawnSeen.put(entityId, now);
            if (ownerRef.despawnSeen.size() > DESPAWN_PRUNE_THRESHOLD) {
                ownerRef.despawnSeen.entrySet()
                        .removeIf(entry -> now - entry.getValue() > DESPAWN_WINDOW_MS);
            }
        }
        Map<String, String> context = new LinkedHashMap<>();
        context.put("mobId", mobId == null ? "" : mobId);
        context.put("source", source == null ? "" : source);
        context.put("reason", reason == null ? "" : reason);
        ownerRef.fireTrigger(TriggerType.onMobDespawn, context);
    }

    void evaluateLowHealth(UUID playerId, double percent) {
        if (playerId == null) {
            return;
        }
        int threshold = ownerRef.definition.lowHealthPercent();
        if (percent >= threshold) {
            ownerRef.lowHealthArmed.put(playerId, Boolean.TRUE);
            return;
        }
        if (!ownerRef.lowHealthArmed.getOrDefault(playerId, Boolean.TRUE)) {
            return;
        }
        ownerRef.lowHealthArmed.put(playerId, Boolean.FALSE);
        Map<String, String> context = new LinkedHashMap<>();
        context.put("player", playerId.toString());
        context.put("healthPercent", String.format(Locale.ROOT, "%.2f", percent));
        ownerRef.fireTrigger(TriggerType.onLowHealth, context);
    }

    void onItemPickup(IngressEvent event) {
        Map<String, Object> payload = event.payload();
        UUID playerId = EventIngressKeys.player(payload);
        Map<String, String> context = new LinkedHashMap<>();
        context.put("player", playerId == null ? "" : playerId.toString());
        context.put("itemId", text(payload, EventIngressKeys.KEY_ITEM_ID));
        context.put("amount", text(payload, EventIngressKeys.KEY_AMOUNT));
        ownerRef.fireTrigger(TriggerType.onItemPickup, context);
    }

    void onItemDrop(IngressEvent event) {
        Map<String, Object> payload = event.payload();
        UUID playerId = EventIngressKeys.player(payload);
        Map<String, String> context = new LinkedHashMap<>();
        context.put("player", playerId == null ? "" : playerId.toString());
        context.put("itemId", text(payload, EventIngressKeys.KEY_ITEM_ID));
        context.put("amount", text(payload, EventIngressKeys.KEY_AMOUNT));
        ownerRef.fireTrigger(TriggerType.onItemDrop, context);
    }

    void onPlayerChat(IngressEvent event) {
        Map<String, Object> payload = event.payload();
        UUID playerId = EventIngressKeys.player(payload);
        Map<String, String> context = new LinkedHashMap<>();
        context.put("player", playerId == null ? "" : playerId.toString());
        context.put("channel", text(payload, EventIngressKeys.KEY_CHANNEL));
        context.put("message", text(payload, EventIngressKeys.KEY_MESSAGE));
        ownerRef.fireTrigger(TriggerType.onPlayerChat, context);
    }

    void onPotionEffect(IngressEvent event) {
        Map<String, Object> payload = event.payload();
        UUID playerId = EventIngressKeys.player(payload);
        Map<String, String> context = new LinkedHashMap<>();
        context.put("player", playerId == null ? "" : playerId.toString());
        context.put("effectType", text(payload, EventIngressKeys.KEY_EFFECT_TYPE));
        context.put("amplifier", text(payload, EventIngressKeys.KEY_AMPLIFIER));
        context.put("duration", text(payload, EventIngressKeys.KEY_DURATION));
        ownerRef.fireTrigger(TriggerType.onPotionEffect, context);
    }

    void onInteractEntity(IngressEvent event) {
        Map<String, Object> payload = event.payload();
        UUID playerId = EventIngressKeys.player(payload);
        Map<String, String> context = new LinkedHashMap<>();
        context.put("player", playerId == null ? "" : playerId.toString());
        context.put("entityUuid", text(payload, EventIngressKeys.KEY_ENTITY));
        context.put("entityType", text(payload, EventIngressKeys.KEY_ENTITY_TYPE));
        context.put("mobId", text(payload, EventIngressKeys.KEY_MOB_ID));
        ownerRef.fireTrigger(TriggerType.onInteractEntity, context);
    }

    void onScoreUpdate(IngressEvent event) {
        UUID playerId = EventIngressKeys.player(event.payload());
        if (playerId == null) {
            return;
        }
        ownerRef.fireTrigger(TriggerType.onScoreUpdate, scoreContext(playerId));
    }

    Map<String, String> scoreContext(UUID playerId) {
        ScoreTracker tracker = ownerRef.score;
        ScoreStats stats = tracker == null ? null
                : tracker.snapshot(ownerRef.instance.instanceId()).get(playerId);
        double damage = stats == null ? 0.0D : stats.damage();
        double kills = stats == null ? 0.0D : stats.kills();
        double heal = stats == null ? 0.0D : stats.heal();
        double death = stats == null ? 0.0D : stats.death();
        double defense = stats == null ? 0.0D : stats.defense();
        Map<String, String> context = new LinkedHashMap<>();
        context.put("player", playerId.toString());
        context.put("damage", whole(damage));
        context.put("kills", whole(kills));
        context.put("heal", whole(heal));
        context.put("death", whole(death));
        context.put("defense", whole(defense));
        context.put("total", whole(damage + kills + heal + death + defense));
        return context;
    }
}
