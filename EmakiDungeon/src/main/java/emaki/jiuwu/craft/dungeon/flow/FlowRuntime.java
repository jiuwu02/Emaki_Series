package emaki.jiuwu.craft.dungeon.flow;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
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
import org.bukkit.GameRule;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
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
import emaki.jiuwu.craft.dungeon.score.ScoreStats;
import emaki.jiuwu.craft.dungeon.score.ScoreTracker;
import emaki.jiuwu.craft.dungeon.script.TriggerSink;
import emaki.jiuwu.craft.dungeon.trigger.TriggerType;
import emaki.jiuwu.craft.corelib.api.debug.FailureRecorder;
import java.time.Duration;
import java.util.LinkedHashMap;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public final class FlowRuntime {

    final DungeonInstance instance;
    final FlowDefinition definition;
    final Adjudicator adjudicator;
    private final MessageAccess messages;
    private final Consumer<UUID> teleportPermit;
    final Plugin plugin;
    final EmakiScheduling dispatcher;
    volatile FlowControllers controllers;
    volatile PlayerStateHook stateHook;
    volatile TriggerSink scriptSink;
    volatile boolean scriptTakeover;
    volatile DebugLoggerAccess debug;
    volatile ScoreTracker score;

    final AtomicLong generation = new AtomicLong();
    final Set<TaskToken> scheduledTasks = ConcurrentHashMap.newKeySet();
    volatile boolean running = true;
    final Map<String, Object> facts = new ConcurrentHashMap<>();
    final Map<UUID, BossBar> hintBossBars = new ConcurrentHashMap<>();
    final Set<String> openedGates = ConcurrentHashMap.newKeySet();
    final Set<String> triggeredSpawns = ConcurrentHashMap.newKeySet();
    final Map<UUID, Long> despawnSeen = new ConcurrentHashMap<>();
    final Map<UUID, Boolean> lowHealthArmed = new ConcurrentHashMap<>();
    final Map<String, Map<UUID, StreakState>> killStreaks = new ConcurrentHashMap<>();
    final Map<UUID, Set<String>> appliedModifiers = new ConcurrentHashMap<>();
    final Map<String, Long> shieldMobAt = new ConcurrentHashMap<>();
    volatile boolean daylightOverridden;
    private volatile int livePartySize;
    volatile List<UUID> liveAudience = List.of();
    private volatile int liveMobsAlive;
    private int moduleTicks;
    volatile int currentRoomOrder = Integer.MIN_VALUE;
    volatile String checkpointId = "";
    private static final int MAX_TIMELINE = 50;
    private final long createdAt = System.currentTimeMillis();
    private final List<String> timeline = new ArrayList<>();

    static final class StreakState {

        int count;
        long at;
    }

    public FlowRuntime(DungeonInstance instance,
            FlowDefinition definition,
            Adjudicator adjudicator,
            MessageAccess messages,
            Consumer<UUID> teleportPermit,
            Plugin plugin,
            EmakiScheduling dispatcher) {
        this.instance = instance;
        this.definition = definition;
        this.adjudicator = adjudicator;
        this.messages = messages;
        this.teleportPermit = teleportPermit;
        this.plugin = plugin;
        this.dispatcher = dispatcher;
        if (!definition.rooms().isEmpty()) {
            this.currentRoomOrder = definition.rooms().get(0).order() - 1;
        }
        adjudicator.evaluator().bindLive(this::contributeLive);
        schedule(() -> dispatcher.runGlobalTimer(plugin, this::tickModules, 20L, 20L), "副本模块周期任务");
        submitLiveRefresh();
    }

    public void bindControllers(FlowControllers controllers) { new FlowRuntimeDelegate(this).bindControllers(controllers); }

    public void bindStateHook(PlayerStateHook stateHook) { new FlowRuntimeDelegate(this).bindStateHook(stateHook); }

    public void bindScript(TriggerSink scriptSink) { new FlowRuntimeDelegate(this).bindScript(scriptSink); }

    public void setScriptTakeover(boolean scriptTakeover) { new FlowRuntimeDelegate(this).setScriptTakeover(scriptTakeover); }

    public void bindDebug(DebugLoggerAccess debug) { new FlowRuntimeDelegate(this).bindDebug(debug); }

    public void bindScore(ScoreTracker score) { new FlowRuntimeDelegate(this).bindScore(score); }

    void contributeLive(UUID playerId, Map<String, Object> variables) {
        int partySize = livePartySize;
        int mobsAlive = liveMobsAlive;
        World world = Bukkit.getWorld(instance.instanceId());
        if (Bukkit.isPrimaryThread() && world != null
                && Bukkit.isOwnedByCurrentRegion(world.getSpawnLocation())) {
            try {
                partySize = world.getPlayers().size();
                mobsAlive = aliveMobs(world);
                livePartySize = partySize;
                liveMobsAlive = mobsAlive;
            } catch (Throwable ignored) {
                FailureRecorder.recordIgnoredFailure("EmakiDungeon", "FlowRuntime.java#3", ignored);
            }
        }
        for (Map.Entry<String, Object> entry : factsView().entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                variables.put(DungeonConditions.FACT_PREFIX + entry.getKey(), entry.getValue());
            }
        }
        variables.put(DungeonConditions.FACT_PREFIX + Facts.PARTY_SIZE, partySize);
        variables.put(DungeonConditions.FACT_PREFIX + Facts.TIME_ELAPSED,
                (int) ((System.currentTimeMillis() - createdAt) / 1000L));
        variables.put(DungeonConditions.FACT_PREFIX + Facts.MOBS_ALIVE, mobsAlive);
        ScoreTracker tracker = score;
        if (tracker == null || playerId == null) {
            return;
        }
        ScoreStats stats = tracker.snapshot(instance.instanceId()).get(playerId);
        double damage = stats == null ? 0.0D : stats.damage();
        double kills = stats == null ? 0.0D : stats.kills();
        double heal = stats == null ? 0.0D : stats.heal();
        double death = stats == null ? 0.0D : stats.death();
        double defense = stats == null ? 0.0D : stats.defense();
        variables.put(DungeonConditions.FACT_PREFIX + Facts.SCORE_DAMAGE, damage);
        variables.put(DungeonConditions.FACT_PREFIX + Facts.SCORE_KILLS, kills);
        variables.put(DungeonConditions.FACT_PREFIX + Facts.SCORE_HEAL, heal);
        variables.put(DungeonConditions.FACT_PREFIX + Facts.SCORE_DEATH, death);
        variables.put(DungeonConditions.FACT_PREFIX + Facts.SCORE_DEFENSE, defense);
        variables.put(DungeonConditions.FACT_PREFIX + Facts.SCORE_TOTAL,
                damage + kills + heal + death + defense);
    }

    private static int aliveMobs(World world) {
        int count = 0;
        for (LivingEntity entity : world.getLivingEntities()) {
            if (!(entity instanceof Player)) {
                count++;
            }
        }
        return count;
    }

    void anchor(String message) { new FlowRuntimeDelegate(this).anchor(message); }

    public long instanceGeneration() { return new FlowRuntimeDelegate(this).instanceGeneration(); }

    public boolean isCurrentGeneration(long expected) { return new FlowRuntimeDelegate(this).isCurrentGeneration(expected); }

    public void shutdown() { new FlowRuntimeDelegate(this).shutdown(); }

    boolean schedule(Supplier<TaskToken> action, String description) { return new FlowRuntimeDelegate(this).schedule(action, description); }

    public boolean scheduleGlobal(long delayTicks, String description, Runnable task) { return new FlowRuntimeDelegate(this).scheduleGlobal(delayTicks, description, task); }

    public boolean isScriptTakeover() { return new FlowRuntimeDelegate(this).isScriptTakeover(); }

    void fireTrigger(TriggerType type, Map<String, String> context) { new FlowRuntimeDelegate(this).fireTrigger(type, context); }

    Map<String, String> playerCtx(UUID playerId, String key, String value) { return new FlowRuntimeDelegate(this).playerCtx(playerId, key, value); }

    public FlowDefinition definition() { return new FlowRuntimeDelegate(this).definition(); }

    public Adjudicator adjudicator() { return new FlowRuntimeDelegate(this).adjudicator(); }

    public DungeonInstance instance() { return new FlowRuntimeDelegate(this).instance(); }

    public void setFact(String key, Object value) { new FlowRuntimeDelegate(this).setFact(key, value); }

    public Object fact(String key) { return new FlowRuntimeDelegate(this).fact(key); }

    public Map<String, Object> factsView() { return new FlowRuntimeDelegate(this).factsView(); }

    public void clearHintBossBar(UUID playerId) { new FlowRuntimeDelegate(this).clearHint(playerId); }

    public void recordFlowEvent(String kind, String detail) {
        long elapsed = (System.currentTimeMillis() - createdAt) / 1000L;
        String line = "+" + elapsed + "s [" + kind + "] " + detail;
        anchor("flow event | instance=" + instance.instanceId() + " | " + line);
        synchronized (timeline) {
            timeline.add(line);
            if (timeline.size() > MAX_TIMELINE) {
                timeline.remove(0);
            }
        }
    }

    public List<String> timelineView() {
        synchronized (timeline) {
            return List.copyOf(timeline);
        }
    }

    public int openedGateCount() { return new FlowRuntimeDelegate(this).openedGateCount(); }

    public int triggeredSpawnCount() { return new FlowRuntimeDelegate(this).triggeredSpawnCount(); }

    public int factInt(String key, int fallback) { return new FlowRuntimeDelegate(this).factInt(key, fallback); }

    public boolean factFlag(String key) { return new FlowRuntimeDelegate(this).factFlag(key); }

    public boolean isGateOpened(String gateId) { return new FlowRuntimeDelegate(this).isGateOpened(gateId); }

    public boolean hasTriggeredSpawn(String spawnId) { return new FlowRuntimeDelegate(this).hasTriggeredSpawn(spawnId); }

    public void markSpawnTriggered(String spawnId) { new FlowRuntimeDelegate(this).markSpawnTriggered(spawnId); }

    public int currentRoomOrder() { return new FlowRuntimeDelegate(this).currentRoomOrder(); }

    public String checkpointId() { return new FlowRuntimeDelegate(this).checkpointId(); }

    public void onEvent(IngressEvent event) {
        if (event == null) {
            return;
        }
        switch (event.trigger()) {
            case EventIngressKeys.ZONE -> onZone(event);
            case EventIngressKeys.RANGE -> onRange(event);
            case EventIngressKeys.BLOCK -> onBlockClick(event);
            case EventIngressKeys.ITEM -> onItemInteract(event);
            case EventIngressKeys.DEATH -> onEntityDeath(event);
            case EventIngressKeys.MOB_DEATH -> onMobDeath(event);
            case EventIngressKeys.ACTIVATE -> onActivate(event);
            case EventIngressKeys.REDSTONE -> onRedstone(event);
            case EventIngressKeys.PLAYER_STATE -> {
                boolean death = "death".equals(event.payload().get("kind"));
                if (stateHook != null && death) {
                    stateHook.onPlayerDeath(instance, DeathFacts.contextOf(event.payload()));
                }
                if (death) {
                    resetKillStreaks(EventIngressKeys.player(event.payload()));
                }
            }
            case EventIngressKeys.CHEST -> onChestOpen(event);
            case EventIngressKeys.PLAYER_DAMAGE -> onPlayerDamage(event);
            case EventIngressKeys.PLAYER_HEAL -> onPlayerHeal(event);
            case EventIngressKeys.MOB_DAMAGE -> onMobDamage(event);
            case EventIngressKeys.MOB_DESPAWN -> onMobDespawn(event);
            case EventIngressKeys.ITEM_PICKUP -> onItemPickup(event);
            case EventIngressKeys.ITEM_DROP -> onItemDrop(event);
            case EventIngressKeys.PLAYER_CHAT -> onPlayerChat(event);
            case EventIngressKeys.SCORE_UPDATE -> onScoreUpdate(event);
            case EventIngressKeys.POTION_EFFECT -> onPotionEffect(event);
            case EventIngressKeys.INTERACT_ENTITY -> onInteractEntity(event);
            default -> {
            }
        }
    }

    void onChestOpen(IngressEvent event) { new FlowRuntimeDelegate(this).onChestOpen(event); }

    private void onMobDeath(IngressEvent event) { new FlowRuntimeDelegate(this).onMobDeath(event); }

    private void onPlayerDamage(IngressEvent event) { new FlowRuntimeDelegate(this).onPlayerDamage(event); }

    private void onPlayerHeal(IngressEvent event) { new FlowRuntimeDelegate(this).onPlayerHeal(event); }

    private void onMobDamage(IngressEvent event) { new FlowRuntimeDelegate(this).onMobDamage(event); }

    private void onMobDespawn(IngressEvent event) { new FlowRuntimeDelegate(this).onMobDespawn(event); }

    private void onItemPickup(IngressEvent event) { new FlowRuntimeDelegate(this).onItemPickup(event); }

    private void onItemDrop(IngressEvent event) { new FlowRuntimeDelegate(this).onItemDrop(event); }

    private void onPlayerChat(IngressEvent event) { new FlowRuntimeDelegate(this).onPlayerChat(event); }

    private void onScoreUpdate(IngressEvent event) { new FlowRuntimeDelegate(this).onScoreUpdate(event); }

    private void onPotionEffect(IngressEvent event) { new FlowRuntimeDelegate(this).onPotionEffect(event); }

    private void onInteractEntity(IngressEvent event) { new FlowRuntimeDelegate(this).onInteractEntity(event); }

    void fireMobDespawn(UUID entityId, String mobId, String source, String reason) {
        new FlowRuntimeDelegate(this).fireMobDespawn(entityId, mobId, source, reason);
    }

    void evaluateLowHealth(UUID playerId, double percent) {
        new FlowRuntimeDelegate(this).evaluateLowHealth(playerId, percent);
    }

    Map<String, String> scoreContext(UUID playerId) {
        return new FlowRuntimeDelegate(this).scoreContext(playerId);
    }

    public MobOrigin mobOriginOf(UUID entityId) { return new FlowRuntimeDelegate(this).mobOriginOf(entityId); }

    private EvalContext zoneContext(UUID playerId, Map<String, Object> payload) {
        Map<String, Object> merged = new HashMap<>(factsView());
        if (payload != null) {
            merged.putAll(payload);
        }
        return new EvalContext(playerId, merged);
    }

    private void onZone(IngressEvent event) {
        String zoneId = event.sourceId();
        Map<String, Object> payload = event.payload();
        UUID playerId = EventIngressKeys.player(payload);
        anchor("zone event consumed | instance=" + instance.instanceId()
                + " | zone=" + zoneId
                + " | entered=" + payload.get(Facts.REGION_ENTERED)
                + " | left=" + payload.get(Facts.REGION_LEFT));
        EvalContext context = new EvalContext(playerId, payload);

        FlowModules.TriggerZoneDef triggerZone = definition.triggerZones().get(zoneId);
        if (triggerZone != null && triggerZone.head().enabled()) {
            boolean zoneAllowed =
                    adjudicator.adjudicate(triggerZone.head(), triggerZone.conditions(), context, playerId).allowed();
            if (zoneAllowed && Boolean.TRUE.equals(payload.get(Facts.REGION_ENTERED))) {
                fireTrigger(TriggerType.onRegionEnter,
                        playerCtx(playerId, "triggerId", zoneId));
            }
        }

        FlowModules.CheckpointDef checkpoint = definition.checkpoints().get(zoneId);
        if (checkpoint != null && checkpoint.head().enabled() && checkpoint.region() != null
                && payload.get(Facts.REGION_ENTERED) != null) {
            EvalContext checkpointContext = new EvalContext(playerId, payload);
            if (adjudicator.adjudicate(checkpoint.head(), checkpoint.conditions(), checkpointContext, playerId).allowed()) {
                checkpointId = checkpoint.recordId();
                recordFlowEvent("checkpoint", "id=" + checkpoint.recordId());
                fireTrigger(TriggerType.onCheckpoint,
                        playerCtx(playerId, "checkpointId", checkpoint.recordId()));
            }
        }

        FlowModules.TeleportZoneDef teleportZone = definition.teleportZones().get(zoneId);
        if (teleportZone != null && teleportZone.head().enabled()
                && Boolean.TRUE.equals(payload.get(Facts.REGION_ENTERED))) {
            EvalContext zoneContext = new EvalContext(playerId, payload);
            if (adjudicator.adjudicate(teleportZone.head(), teleportZone.conditions(), zoneContext, playerId).allowed()) {
                submitTeleport(playerId, teleportZone.target());
            }
        }

        FlowModules.BoundaryZoneDef boundaryZone = definition.boundaryZones().get(zoneId);
        if (boundaryZone != null && boundaryZone.head().enabled()
                && Boolean.TRUE.equals(payload.get(Facts.REGION_LEFT))) {
            EvalContext boundaryContext = new EvalContext(playerId, payload);
            if (adjudicator.evaluator().evaluateAll(boundaryZone.conditions(), "AND", boundaryContext)) {
                submitTeleport(playerId, boundaryZone.pullback() != null
                        ? boundaryZone.pullback()
                        : boundaryZone.region().center());
            }
        }

        FlowModules.RoomTimerDef roomTimer = definition.roomTimers().get(zoneId);
        if (roomTimer != null && roomTimer.head().enabled()
                && Boolean.TRUE.equals(payload.get(Facts.REGION_ENTERED))) {
            EvalContext timerContext = new EvalContext(playerId, payload);
            var verdict = adjudicator.adjudicate(roomTimer.head(), roomTimer.conditions(), timerContext, playerId);
            anchor("room timer adjudicated | instance=" + instance.instanceId()
                    + " | zone=" + zoneId + " | allowed=" + verdict.allowed()
                    + " | exhausted=" + verdict.exhaustedTier()
                    + " | conditionFailed=" + verdict.conditionFailed());
            if (verdict.allowed()) {
                scheduleRoomTimer(roomTimer, playerId);
            }
        }

        handleRoomZone(zoneId, playerId, payload);

        FlowModules.EffectZoneDef effectZone = definition.effectZones().get(zoneId);
        if (effectZone != null && effectZone.head().enabled()
                && Boolean.TRUE.equals(payload.get("effect_tick"))) {
            if (adjudicator.adjudicate(effectZone.head(), effectZone.conditions(), context, playerId).allowed()) {
                applyEffectList(playerId, effectZone.effects());
            }
        }

        FlowModules.HealZoneDef healZone = definition.healZones().get(zoneId);
        if (healZone != null && healZone.head().enabled()
                && Boolean.TRUE.equals(payload.get("heal_tick"))) {
            if (adjudicator.adjudicate(healZone.head(), healZone.conditions(),
                    zoneContext(playerId, payload), playerId).allowed()) {
                applyHeal(playerId, healZone.amount());
            }
        }

        FlowModules.BuffZoneDef buffZone = definition.buffZones().get(zoneId);
        if (buffZone != null && buffZone.head().enabled()) {
            if (Boolean.TRUE.equals(payload.get("buff_tick"))) {
                if (adjudicator.adjudicate(buffZone.head(), buffZone.conditions(),
                        zoneContext(playerId, payload), playerId).allowed()) {
                    applyEffectList(playerId, buffZone.effects());
                }
            } else if (Boolean.TRUE.equals(payload.get(Facts.REGION_LEFT))) {
                clearEffectList(playerId, buffZone.effects());
            }
        }

        FlowModules.ShieldZoneDef shieldZone = definition.shieldZones().get(zoneId);
        if (shieldZone != null && shieldZone.head().enabled() && shieldZone.mob().isBlank()
                && Boolean.TRUE.equals(payload.get("shield_tick"))) {
            if (adjudicator.adjudicate(shieldZone.head(), shieldZone.conditions(),
                    zoneContext(playerId, payload), playerId).allowed()) {
                applyShield(playerId, shieldZone.amount());
            }
        }

        FlowModules.VariableZoneDef variableZone = definition.variableZones().get(zoneId);
        if (variableZone != null && variableZone.head().enabled() && !variableZone.key().isBlank()) {
            if (Boolean.TRUE.equals(payload.get(Facts.REGION_ENTERED))) {
                if (adjudicator.adjudicate(variableZone.head(), variableZone.conditions(),
                        zoneContext(playerId, payload), playerId).allowed()) {
                    setFact(variableZone.key(), variableZone.value());
                }
            } else if (Boolean.TRUE.equals(payload.get(Facts.REGION_LEFT))
                    && variableZone.value().equals(String.valueOf(fact(variableZone.key())))) {
                setFact(variableZone.key(),
                        variableZone.leaveValue().isBlank() ? null : variableZone.leaveValue());
            }
        }

        FlowModules.OptionDef option = definition.options().get(zoneId);
        if (option != null && option.head().enabled()
                && Boolean.TRUE.equals(payload.get(Facts.REGION_ENTERED))) {
            EvalContext optionContext = new EvalContext(playerId, payload);
            if (adjudicator.adjudicate(option.head(), option.conditions(), optionContext, playerId).allowed()
                    && controllers != null && playerId != null) {
                controllers.handleOptionTrigger(this, option.optionId(), playerId);
            }
        }

        FlowModules.ExitPointDef exitPoint = definition.exitPoints().get(zoneId);
        if (exitPoint != null && exitPoint.head().enabled()
                && Boolean.TRUE.equals(payload.get(Facts.REGION_ENTERED)) && playerId != null) {
            EvalContext exitContext = new EvalContext(playerId, payload);
            if (adjudicator.adjudicate(exitPoint.head(), exitPoint.conditions(), exitContext, playerId).allowed()
                    && controllers != null) {
                anchor("exit point triggered | instance=" + instance.instanceId()
                        + " | exit=" + exitPoint.head().id());
                recordFlowEvent("exit_point", "exit=" + exitPoint.head().id());
                dispatcher.runGlobal(plugin, () -> {
                    FlowControllers bound = controllers;
                    if (bound == null) {
                        return;
                    }
                    org.bukkit.entity.Player player = plugin.getServer().getPlayer(playerId);
                    if (player == null || !player.isOnline()) {
                        return;
                    }
                    bound.handleExitPoint(this, exitPoint, playerId);
                });
            }
        }
    }

    private void handleRoomZone(String roomId, UUID playerId, Map<String, Object> payload) { new FlowRuntimeDelegate(this).handleRoomZone(roomId, playerId, payload); }

    public String currentRoomId() { return new FlowRuntimeDelegate(this).currentRoomId(); }

    void notifyRoomEntered(String roomId, UUID playerId) { new FlowRuntimeDelegate(this).notifyRoomEntered(roomId, playerId); }

    public void scriptEnterRoom(String roomId) { new FlowRuntimeDelegate(this).scriptEnterRoom(roomId); }

    public void scriptHint(String text, String channel) { new FlowRuntimeDelegate(this).scriptHint(text, channel); }

    public void scriptHintNow(String text, String channel) { new FlowRuntimeDelegate(this).scriptHintNow(text, channel); }

    void syncStragglers(String previousRoomId, UUID arrivingPlayer) {
        if (previousRoomId.isEmpty() || arrivingPlayer == null) {
            return;
        }
        FlowModules.RoomDef previousRoom = null;
        for (FlowModules.RoomDef room : definition.rooms()) {
            if (room.id().equals(previousRoomId)) {
                previousRoom = room;
                break;
            }
        }
        if (previousRoom == null || previousRoom.region() == null) {
            return;
        }
        Player arriving = Bukkit.getPlayer(arrivingPlayer);
        if (arriving == null) {
            return;
        }
        Location target = arriving.getLocation().clone();
        FlowRegion region = previousRoom.region();
        instance.commands().submit(new WorldCommand() {
            @Override
            public int blockCost() {
                return 0;
            }

            @Override
            public WorldCommandTarget target() {
                return WorldCommandTarget.GLOBAL;
            }

            @Override
            public void execute() {
                World world = target.getWorld();
                if (world == null) {
                    return;
                }
                List<UUID> stragglers = new ArrayList<>();
                for (Player member : world.getPlayers()) {
                    if (member.getUniqueId().equals(arrivingPlayer)) {
                        continue;
                    }
                    Location location = member.getLocation();
                    if (region.contains(location.getX(), location.getY(), location.getZ())) {
                        stragglers.add(member.getUniqueId());
                    }
                }
                for (UUID straggler : stragglers) {
                    submitTeleportTo(straggler, target);
                }
            }
        });
    }

    private void submitTeleportTo(UUID playerId, Location destination) {
        Location target = destination.clone();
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
                if (player == null) {
                    return;
                }
                teleportPermit.accept(playerId);
                player.teleportAsync(target);
            }
        });
    }

    private void onRange(IngressEvent event) { new FlowRuntimeDelegate(this).onRange(event); }

    private void onBlockClick(IngressEvent event) { new FlowRuntimeDelegate(this).onBlockClick(event); }

    private void onItemInteract(IngressEvent event) { new FlowRuntimeDelegate(this).onItemInteract(event); }

    private void onEntityDeath(IngressEvent event) { new FlowRuntimeDelegate(this).onEntityDeath(event); }

    void evaluateKillTargets(String mobId, String mobType, UUID playerId) { new FlowRuntimeDelegate(this).evaluateKillTargets(mobId, mobType, playerId); }

    private void onActivate(IngressEvent event) { new FlowRuntimeDelegate(this).onActivate(event); }

    private void onRedstone(IngressEvent event) { new FlowRuntimeDelegate(this).onRedstone(event); }

    public void evaluateGates(UUID playerId) { new FlowRuntimeDelegate(this).evaluateGates(playerId); }

    private void scheduleRoomTimer(FlowModules.RoomTimerDef roomTimer, UUID playerId) {
        String key = "room_timer:" + roomTimer.head().id();
        if (factFlag(key)) {
            anchor("room timer already scheduled | instance=" + instance.instanceId()
                    + " | timer=" + roomTimer.head().id());
            return;
        }
        long expected = generation.get();
        long deadline = System.currentTimeMillis() + roomTimer.seconds() * 1000L;
        boolean scheduled = scheduleRoomTimerTick(roomTimer, playerId, expected, roomTimer.seconds());
        if (!scheduled) {
            anchor("room timer aborted | instance=" + instance.instanceId()
                    + " | timer=" + roomTimer.head().id() + " | reason=调度被拒绝");
            return;
        }
        setFact(key, true);
        setFact(key + ":deadline", deadline);
        anchor("room timer scheduled | instance=" + instance.instanceId()
                + " | timer=" + roomTimer.head().id() + " | seconds=" + roomTimer.seconds());
    }

    private boolean scheduleRoomTimerTick(FlowModules.RoomTimerDef roomTimer, UUID playerId,
            long expected, int remaining) {
        return scheduleGlobal(20L, "房间倒计时 " + roomTimer.head().id(), () -> {
            if (!isCurrentGeneration(expected)) {
                anchor("room timer discarded | instance=" + instance.instanceId()
                        + " | timer=" + roomTimer.head().id() + " | reason=实例代际已失效");
                return;
            }
            int after = Math.max(0, remaining - 1);
            Map<String, String> context = new LinkedHashMap<>();
            context.put("moduleId", roomTimer.head().id());
            context.put("remainingSeconds", String.valueOf(after));
            fireTrigger(TriggerType.onTimerTick, context);
            setFact(Facts.TIMER_REMAINING, after);
            if (remaining <= 1) {
                fireRoomTimer(roomTimer, playerId, expected);
                return;
            }
            if (!scheduleRoomTimerTick(roomTimer, playerId, expected, after)) {
                anchor("room timer aborted | instance=" + instance.instanceId()
                        + " | timer=" + roomTimer.head().id() + " | reason=调度被拒绝");
            }
        });
    }

    private void fireRoomTimer(FlowModules.RoomTimerDef roomTimer, UUID playerId, long expected) {
        if (!isCurrentGeneration(expected)) {
            anchor("room timer discarded | instance=" + instance.instanceId()
                    + " | timer=" + roomTimer.head().id() + " | reason=实例代际已失效");
            return;
        }
        if (!adjudicator.evaluator().evaluateAll(roomTimer.conditions(), "AND",
                new EvalContext(playerId, factsView()))) {
            anchor("room timer conditions unmet | instance=" + instance.instanceId()
                    + " | timer=" + roomTimer.head().id());
            return;
        }
        anchor("room timer fired | instance=" + instance.instanceId()
                + " | timer=" + roomTimer.head().id());
        recordFlowEvent("room_timer", "timer=" + roomTimer.head().id());
        if (instance.commands() == null) {
            anchor("room timer aborted | instance=" + instance.instanceId()
                    + " | reason=commands_null");
            return;
        }
        setFact(Facts.timerMark(roomTimer.head().id()), true);
        setFact(Facts.TIMER_REMAINING, 0);
        executeActions(List.of(roomTimer.onZero()),
                new EvalContext(playerId, Map.of()), playerId);
    }

    public void executeActions(List<FlowActionDef> actions, EvalContext context, UUID playerId) { new FlowRuntimeDelegate(this).executeActions(actions, context, playerId); }

    void executeAction(FlowActionDef action, EvalContext context, UUID playerId) {
        switch (action.type()) {
            case "hint" -> submitHint(playerId, action.param("text", ""), action.param("channel", "message"));
            case "message" -> submitMessage(playerId, action.param("key", ""), action.param("channel", "message"));
            case "command" -> submitConsoleCommand(replacePlayer(action.param("command", ""), playerId));
            case "teleport" -> submitTeleport(playerId, new FlowPoint(
                    action.paramDouble("x", 0.0D),
                    action.paramDouble("y", 64.0D),
                    action.paramDouble("z", 0.0D),
                    (float) action.paramDouble("yaw", 0.0D),
                    (float) action.paramDouble("pitch", 0.0D)));
            case "fx" -> submitFx(action);
            case "set_block" -> {
                FlowPoint point = new FlowPoint(
                        action.paramDouble("x", 0.0D),
                        action.paramDouble("y", 64.0D),
                        action.paramDouble("z", 0.0D),
                        0.0F, 0.0F);
                submitSetBlock(playerId, new FlowModules.BlockStateTarget(point, action.param("block_data", "")));
            }
            case "open_gate" -> {
                if (controllers != null) {
                    controllers.openGate(this, action.param("gate", ""), playerId);
                }
            }
            case "spawn_wave" -> {
                if (controllers != null) {
                    controllers.spawnWave(this, action.param("spawn", ""),
                            action.paramInt("wave", 0), playerId);
                }
            }
            case "fail" -> {
                recordFlowEvent("fail", "reason=" + action.param("reason", "scripted"));
                if (controllers != null) {
                    controllers.triggerFail(this, action.param("reason", "scripted"));
                }
            }
            case "complete" -> {
                anchor("complete action | instance=" + instance.instanceId()
                        + " | cause=" + action.param("cause", "flow")
                        + " | controllers=" + (controllers != null));
                recordFlowEvent("complete", "cause=" + action.param("cause", "flow"));
                if (controllers != null) {
                    controllers.triggerComplete(this, action.param("cause", "flow"));
                }
            }
            case "give_temp_item" -> {
                if (controllers != null) {
                    controllers.giveTempItem(this, action.param("item", ""), action.paramInt("amount", 1));
                }
            }
            case "damage" -> submitDamage(action, playerId);
            case "heal" -> submitHeal(action, playerId);
            case "give_effect" -> submitGiveEffect(action, playerId);
            case "set_health" -> submitSetHealth(action, playerId);
            case "spawn_mob" -> submitSpawnMob(action, playerId);
            case "remove_mobs" -> submitRemoveMobs(action);
            case "set_variable" -> applyVariable(action);
            case "broadcast" -> submitHint(null, action.param("text", ""), action.param("channel", "message"));
            case "play_sound" -> submitPlaySound(action);
            case "set_time" -> submitWorldCommand("time set " + Math.max(0, action.paramInt("time", 1000)));
            case "set_weather" -> submitWeather(action);
            case "add_score" -> applyScore(action, playerId);
            case "teleport_all" -> submitTeleportAll(action);
            default -> anchor("unknown action ignored | instance=" + instance.instanceId()
                    + " | type=" + action.type());
        }
    }

    private static boolean flag(FlowActionDef action, String key, boolean fallback) {
        Object value = action.params().get(key);
        if (value instanceof Boolean flag) {
            return flag;
        }
        return value == null ? fallback : Boolean.parseBoolean(String.valueOf(value).trim());
    }

    private List<UUID> targetsOf(UUID playerId, boolean all) {
        if (!all) {
            return playerId == null ? List.of() : List.of(playerId);
        }
        World world = Bukkit.getWorld(instance.instanceId());
        if (world == null) {
            return List.of();
        }
        List<UUID> targets = new ArrayList<>();
        for (Player player : world.getPlayers()) {
            targets.add(player.getUniqueId());
        }
        return targets;
    }

    private WorldCommand entityCommand(UUID playerId, Consumer<Player> action) {
        return new WorldCommand() {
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
                    action.accept(player);
                }
            }
        };
    }

    private void submitDamage(FlowActionDef action, UUID playerId) {
        double amount = action.paramDouble("amount", 1.0D);
        if (amount <= 0.0D) {
            return;
        }
        for (UUID target : targetsOf(playerId, flag(action, "all", false))) {
            instance.commands().submit(entityCommand(target, player -> player.damage(amount)));
        }
    }

    private void submitHeal(FlowActionDef action, UUID playerId) {
        double amount = action.paramDouble("amount", 1.0D);
        if (amount <= 0.0D) {
            return;
        }
        for (UUID target : targetsOf(playerId, flag(action, "all", false))) {
            instance.commands().submit(entityCommand(target, player -> player.heal(amount)));
        }
    }

    private void submitGiveEffect(FlowActionDef action, UUID playerId) {
        String effect = action.param("effect", "");
        NamespacedKey key = effect.isBlank() ? null : NamespacedKey.fromString(effect.toLowerCase(Locale.ROOT));
        PotionEffectType type = key == null ? null : Registry.MOB_EFFECT.get(key);
        if (type == null) {
            anchor("give_effect ignored | instance=" + instance.instanceId()
                    + " | reason=unknown_effect | effect=" + effect);
            return;
        }
        int amplifier = Math.max(0, action.paramInt("amplifier", 0));
        int duration = Math.max(1, action.paramInt("duration_ticks", 200));
        for (UUID target : targetsOf(playerId, flag(action, "all", false))) {
            instance.commands().submit(entityCommand(target, player -> player.addPotionEffect(
                    new PotionEffect(type, duration, amplifier, true, true))));
        }
    }

    private void submitSetHealth(FlowActionDef action, UUID playerId) {
        boolean byPercent = action.params().containsKey("percent");
        double value = byPercent
                ? action.paramDouble("percent", 100.0D)
                : action.paramDouble("health", 20.0D);
        for (UUID target : targetsOf(playerId, flag(action, "all", false))) {
            instance.commands().submit(entityCommand(target, player -> {
                double max = DungeonConditions.maxHealth(player);
                double health = byPercent ? max * Math.max(0.0D, Math.min(100.0D, value)) / 100.0D : value;
                player.setHealth(Math.max(0.0D, Math.min(max, health)));
            }));
        }
    }

    private FlowPoint pointOf(FlowActionDef action, UUID playerId) {
        if (action.params().containsKey("x") || action.params().containsKey("y")
                || action.params().containsKey("z")) {
            return new FlowPoint(
                    action.paramDouble("x", 0.0D),
                    action.paramDouble("y", 64.0D),
                    action.paramDouble("z", 0.0D),
                    (float) action.paramDouble("yaw", 0.0D),
                    (float) action.paramDouble("pitch", 0.0D));
        }
        if (playerId == null) {
            return null;
        }
        Player player = Bukkit.getPlayer(playerId);
        if (player == null) {
            return null;
        }
        Location location = player.getLocation();
        return new FlowPoint(location.getX(), location.getY(), location.getZ(),
                location.getYaw(), location.getPitch());
    }

    private void submitSpawnMob(FlowActionDef action, UUID playerId) {
        String mobId = action.param("mob", "");
        if (mobId.isBlank()) {
            anchor("spawn_mob ignored | instance=" + instance.instanceId() + " | reason=missing_mob");
            return;
        }
        FlowPoint point = pointOf(action, playerId);
        if (point == null) {
            anchor("spawn_mob ignored | instance=" + instance.instanceId() + " | reason=missing_location");
            return;
        }
        FlowControllers bound = controllers;
        if (bound == null) {
            anchor("spawn_mob ignored | instance=" + instance.instanceId() + " | reason=controllers_absent");
            return;
        }
        bound.spawnMob(this, mobId, point, Math.max(1, action.paramInt("count", 1)));
    }

    public boolean allowSpawn(FlowPoint point) {
        if (point == null || definition.mobCaps().isEmpty()) {
            return true;
        }
        World world = Bukkit.getWorld(instance.instanceId());
        if (world == null) {
            return true;
        }
        EvalContext context = new EvalContext(null, factsView());
        for (FlowModules.MobCapDef cap : definition.mobCaps().values()) {
            if (!cap.head().enabled() || cap.region() == null || !cap.region().contains(point)) {
                continue;
            }
            if (!adjudicator.evaluator().evaluateAll(cap.conditions(), "AND", context)) {
                continue;
            }
            if (aliveIn(world, cap.region()) >= Math.max(0, cap.max())) {
                return false;
            }
        }
        return true;
    }

    private static int aliveIn(World world, FlowRegion region) {
        int count = 0;
        for (LivingEntity entity : world.getLivingEntities()) {
            if (entity instanceof Player) {
                continue;
            }
            Location location = entity.getLocation();
            if (region.contains(location.getX(), location.getY(), location.getZ())) {
                count++;
            }
        }
        return count;
    }

    void applyMobModifiers(LivingEntity entity) {
        if (entity == null || entity instanceof Player || definition.mobModifiers().isEmpty()) {
            return;
        }
        String mobId = MobIdentity.mobIdOf(entity);
        EvalContext context = new EvalContext(null, factsView());
        for (Map.Entry<String, FlowModules.MobModifierDef> entry : definition.mobModifiers().entrySet()) {
            FlowModules.MobModifierDef def = entry.getValue();
            if (!def.head().enabled() || !matchesMob(def.mob(), mobId)) {
                continue;
            }
            if (!adjudicator.evaluator().evaluateAll(def.conditions(), "AND", context)) {
                continue;
            }
            if (!entity.isValid()) {
                continue;
            }
            Set<String> applied = appliedModifiers.computeIfAbsent(entity.getUniqueId(),
                    key -> ConcurrentHashMap.newKeySet());
            if (!applied.add(entry.getKey())) {
                continue;
            }
            applyModifier(entity, def);
        }
    }

    private static void applyModifier(LivingEntity entity, FlowModules.MobModifierDef def) {
        if (def.healthMultiplier() != 1.0D) {
            AttributeInstance maxHealth = entity.getAttribute(Attribute.MAX_HEALTH);
            if (maxHealth != null) {
                double boosted = maxHealth.getValue() * def.healthMultiplier();
                maxHealth.setBaseValue(boosted);
                entity.setHealth(Math.min(boosted, entity.getHealth() * def.healthMultiplier()));
            }
        }
        if (def.damageMultiplier() != 1.0D) {
            AttributeInstance attack = entity.getAttribute(Attribute.ATTACK_DAMAGE);
            if (attack != null) {
                attack.setBaseValue(attack.getValue() * def.damageMultiplier());
            }
        }
        if (def.glow()) {
            entity.setGlowing(true);
        }
        if (!def.namePrefix().isBlank()) {
            entity.customName(MiniMessages.parse(def.namePrefix() + " " + MobIdentity.displayName(entity)));
            entity.setCustomNameVisible(true);
        }
    }

    void resetKillStreaks(UUID playerId) {
        if (playerId == null || killStreaks.isEmpty()) {
            return;
        }
        for (Map.Entry<String, Map<UUID, StreakState>> module : killStreaks.entrySet()) {
            if (module.getValue().remove(playerId) != null) {
                setFact(Facts.killStreak(module.getKey(), playerId), 0);
            }
        }
    }

    private void tickModules() {
        if (!running) {
            return;
        }
        World world = Bukkit.getWorld(instance.instanceId());
        if (world == null) {
            return;
        }
        moduleTicks++;
        tickTimeScale();
        if (moduleTicks % 5 == 0) {
            tickWeather();
        }
        tickKillStreaks();
        submitLiveRefresh();
        if (definition.mobCaps().isEmpty() && definition.mobModifiers().isEmpty()
                && definition.shieldZones().isEmpty()) {
            return;
        }
        instance.commands().submit(new WorldCommand() {
            @Override
            public int blockCost() {
                return 0;
            }

            @Override
            public WorldCommandTarget target() {
                return WorldCommandTarget.GLOBAL;
            }

            @Override
            public void execute() {
                World current = Bukkit.getWorld(instance.instanceId());
                if (current == null) {
                    return;
                }
                tickMobCaps(current);
                tickMobModifiers(current);
                tickShieldMobs(current);
            }
        });
    }

    private void captureLive(World current) {
        try {
            livePartySize = current.getPlayers().size();
            List<UUID> audience = new ArrayList<>();
            for (Player player : current.getPlayers()) {
                audience.add(player.getUniqueId());
            }
            liveAudience = List.copyOf(audience);
            liveMobsAlive = aliveMobs(current);
        } catch (Throwable ignored) {
            FailureRecorder.recordIgnoredFailure("EmakiDungeon", "FlowRuntime.java#4", ignored);
        }
    }

    private void submitLiveRefresh() {
        instance.commands().submit(new WorldCommand() {
            @Override
            public int blockCost() {
                return 0;
            }

            @Override
            public WorldCommandTarget target() {
                return WorldCommandTarget.LOCATION;
            }

            @Override
            public void execute() {
                World current = Bukkit.getWorld(instance.instanceId());
                if (current != null) {
                    captureLive(current);
                }
            }
        });
    }

    private void tickTimeScale() {
        double rate = 1.0D;
        EvalContext context = new EvalContext(null, factsView());
        for (FlowModules.TimeScaleDef def : definition.timeScales().values()) {
            if (!def.head().enabled()
                    || !adjudicator.evaluator().evaluateAll(def.conditions(), "AND", context)) {
                continue;
            }
            rate = Math.max(0.0D, def.rate());
            break;
        }
        if (rate == 1.0D) {
            if (daylightOverridden) {
                daylightOverridden = false;
                submitGameRule(GameRules.ADVANCE_TIME, true);
            }
            return;
        }
        if (!daylightOverridden) {
            daylightOverridden = true;
            submitGameRule(GameRules.ADVANCE_TIME, false);
        }
        long delta = Math.round(20.0D * rate);
        if (delta > 0L) {
            submitWorldCommand("time add " + delta);
        }
    }

    private void tickWeather() {
        EvalContext context = new EvalContext(null, factsView());
        for (FlowModules.WeatherControlDef def : definition.weatherControls().values()) {
            if (!def.head().enabled()
                    || !adjudicator.evaluator().evaluateAll(def.conditions(), "AND", context)) {
                continue;
            }
            submitWorldCommand(def.duration() > 0
                    ? "weather " + def.weather() + " " + def.duration()
                    : "weather " + def.weather());
            break;
        }
    }

    private void tickMobCaps(World world) {
        if (definition.mobCaps().isEmpty()) {
            return;
        }
        EvalContext context = new EvalContext(null, factsView());
        for (FlowModules.MobCapDef cap : definition.mobCaps().values()) {
            if (!cap.head().enabled() || cap.region() == null
                    || !adjudicator.evaluator().evaluateAll(cap.conditions(), "AND", context)) {
                continue;
            }
            List<LivingEntity> inside = new ArrayList<>();
            for (LivingEntity entity : world.getLivingEntities()) {
                if (entity instanceof Player) {
                    continue;
                }
                Location location = entity.getLocation();
                if (cap.region().contains(location.getX(), location.getY(), location.getZ())) {
                    inside.add(entity);
                }
            }
            int excess = inside.size() - Math.max(0, cap.max());
            for (int index = 0; index < excess; index++) {
                LivingEntity entity = inside.get(inside.size() - 1 - index);
                String mobId = MobIdentity.mobIdOf(entity);
                fireMobDespawn(entity.getUniqueId(), mobId, MobIdentity.sourceOf(mobId), "cleanup");
                FlowControllers bound = controllers;
                if (bound != null) {
                    bound.handleMobRemoved(this, entity.getUniqueId());
                }
                entity.remove();
            }
        }
    }

    private void tickMobModifiers(World world) {
        if (definition.mobModifiers().isEmpty()) {
            return;
        }
        Set<UUID> live = new HashSet<>();
        for (LivingEntity entity : world.getLivingEntities()) {
            if (!(entity instanceof Player)) {
                live.add(entity.getUniqueId());
                applyMobModifiers(entity);
            }
        }
        appliedModifiers.keySet().retainAll(live);
    }

    private void tickShieldMobs(World world) {
        if (definition.shieldZones().isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        EvalContext context = new EvalContext(null, factsView());
        for (Map.Entry<String, FlowModules.ShieldZoneDef> entry : definition.shieldZones().entrySet()) {
            FlowModules.ShieldZoneDef def = entry.getValue();
            if (!def.head().enabled() || def.mob().isBlank() || def.region() == null) {
                continue;
            }
            if (now - shieldMobAt.getOrDefault(entry.getKey(), 0L) < Math.max(1, def.intervalTicks()) * 50L) {
                continue;
            }
            if (!adjudicator.evaluator().evaluateAll(def.conditions(), "AND", context)) {
                continue;
            }
            boolean applied = false;
            for (LivingEntity entity : world.getLivingEntities()) {
                if (entity instanceof Player || !matchesMob(def.mob(), MobIdentity.mobIdOf(entity))) {
                    continue;
                }
                Location location = entity.getLocation();
                if (!def.region().contains(location.getX(), location.getY(), location.getZ())) {
                    continue;
                }
                grantAbsorption(entity, def.amount());
                applied = true;
            }
            if (applied) {
                shieldMobAt.put(entry.getKey(), now);
            }
        }
    }

    private void tickKillStreaks() {
        if (killStreaks.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Map<UUID, StreakState>> module : killStreaks.entrySet()) {
            FlowModules.KillStreakDef def = definition.killStreaks().get(module.getKey());
            if (def == null || def.timeoutSeconds() <= 0) {
                continue;
            }
            for (Map.Entry<UUID, StreakState> entry : module.getValue().entrySet()) {
                StreakState state = entry.getValue();
                synchronized (state) {
                    if (state.count <= 0 || now - state.at <= def.timeoutSeconds() * 1000L) {
                        continue;
                    }
                    state.count = 0;
                }
                setFact(Facts.killStreak(module.getKey(), entry.getKey()), 0);
            }
        }
    }

    void restoreWorldRules() {
        if (!daylightOverridden) {
            return;
        }
        daylightOverridden = false;
        Runnable restore = () -> {
            try {
                World target = Bukkit.getWorld(instance.instanceId());
                if (target != null) {
                    target.setGameRule(GameRules.ADVANCE_TIME, true);
                }
            } catch (RuntimeException exception) {
                FailureRecorder.recordIgnoredFailure("EmakiDungeon", "FlowRuntime.java#restore", exception);
            }
        };
        if (Bukkit.isPrimaryThread()) {
            restore.run();
        } else {
            dispatcher.runGlobal(plugin, restore);
        }
    }

    static boolean matchesMob(String filter, String mobId) {
        if (filter == null || filter.isBlank()) {
            return true;
        }
        if (filter.endsWith(":")) {
            return mobId.regionMatches(true, 0, filter, 0, filter.length());
        }
        return filter.equalsIgnoreCase(mobId);
    }

    private void submitRemoveMobs(FlowActionDef action) {
        String mobFilter = action.param("mob", "");
        String spawnFilter = action.param("spawn", "");
        instance.commands().submit(new WorldCommand() {
            @Override
            public int blockCost() {
                return 0;
            }

            @Override
            public WorldCommandTarget target() {
                return WorldCommandTarget.GLOBAL;
            }

            @Override
            public void execute() {
                World world = Bukkit.getWorld(instance.instanceId());
                if (world == null) {
                    return;
                }
                List<LivingEntity> doomed = new ArrayList<>();
                for (LivingEntity entity : world.getLivingEntities()) {
                    if (entity instanceof Player) {
                        continue;
                    }
                    if (!matchesMob(mobFilter, MobIdentity.mobIdOf(entity))) {
                        continue;
                    }
                    if (!spawnFilter.isBlank()) {
                        MobOrigin origin = mobOriginOf(entity.getUniqueId());
                        if (origin == null || !spawnFilter.equals(origin.spawnId())) {
                            continue;
                        }
                    }
                    doomed.add(entity);
                }
                for (LivingEntity entity : doomed) {
                    String mobId = MobIdentity.mobIdOf(entity);
                    fireMobDespawn(entity.getUniqueId(), mobId, MobIdentity.sourceOf(mobId), "cleanup");
                    entity.remove();
                }
            }
        });
    }

    private void applyVariable(FlowActionDef action) {
        String key = action.param("key", "");
        if (key.isBlank()) {
            anchor("set_variable ignored | instance=" + instance.instanceId() + " | reason=missing_key");
            return;
        }
        setFact(key, action.param("value", ""));
        int cooldown = action.paramInt("cooldown", 0);
        if (cooldown > 0) {
            setFact(Facts.cooldown(key), System.currentTimeMillis() + cooldown * 1000L);
        }
    }

    private void submitPlaySound(FlowActionDef action) {
        String sound = action.param("sound", "");
        if (sound.isBlank()) {
            return;
        }
        float volume = (float) action.paramDouble("volume", 1.0D);
        float pitch = (float) action.paramDouble("pitch", 1.0D);
        boolean located = action.params().containsKey("x");
        double x = action.paramDouble("x", 0.0D);
        double y = action.paramDouble("y", 64.0D);
        double z = action.paramDouble("z", 0.0D);
        instance.commands().submit(new WorldCommand() {
            @Override
            public int blockCost() {
                return 0;
            }

            @Override
            public WorldCommandTarget target() {
                return WorldCommandTarget.GLOBAL;
            }

            @Override
            public void execute() {
                World world = Bukkit.getWorld(instance.instanceId());
                if (world == null) {
                    return;
                }
                Sound resolved = SoundParser.resolve(sound);
                if (resolved == null) {
                    return;
                }
                for (Player player : world.getPlayers()) {
                    Location at = located ? new Location(world, x, y, z) : player.getLocation();
                    player.playSound(at, resolved, volume, pitch);
                }
            }
        });
    }

    private void submitWeather(FlowActionDef action) {
        String weather = switch (action.param("weather", "clear").trim().toLowerCase(Locale.ROOT)) {
            case "rain" -> "rain";
            case "thunder" -> "thunder";
            default -> "clear";
        };
        int duration = action.paramInt("duration", 0);
        submitWorldCommand(duration > 0
                ? "weather " + weather + " " + duration
                : "weather " + weather);
    }

    private void grantAbsorption(LivingEntity entity, double amount) {
        if (entity == null || amount <= 0.0D) {
            return;
        }
        double target = Math.max(entity.getAbsorptionAmount(), amount);
        AttributeInstance maxAbsorption = entity.getAttribute(Attribute.MAX_ABSORPTION);
        if (maxAbsorption != null) {
            NamespacedKey key = new NamespacedKey(plugin, "dungeon_shield_max");
            AttributeModifier current = maxAbsorption.getModifier(key);
            double currentBonus = current == null ? 0.0D : current.getAmount();
            double needed = Math.max(0.0D, target - (maxAbsorption.getValue() - currentBonus));
            if (current == null || current.getAmount() < needed) {
                maxAbsorption.removeModifier(key);
                maxAbsorption.addTransientModifier(new AttributeModifier(key, needed,
                        AttributeModifier.Operation.ADD_NUMBER));
            }
        }
        entity.setAbsorptionAmount(target);
    }

    private void submitGameRule(GameRule<Boolean> rule, boolean value) {
        instance.commands().submit(new WorldCommand() {
            @Override
            public int blockCost() {
                return 0;
            }

            @Override
            public WorldCommandTarget target() {
                return WorldCommandTarget.GLOBAL;
            }

            @Override
            public void execute() {
                try {
                    World world = Bukkit.getWorld(instance.instanceId());
                    if (world != null) {
                        world.setGameRule(rule, value);
                    }
                } catch (RuntimeException exception) {
                    FailureRecorder.recordIgnoredFailure("EmakiDungeon", "FlowRuntime.java#gamerule", exception);
                }
            }
        });
    }

    private void submitWorldCommand(String command) {
        if (command.isBlank()) {
            return;
        }
        instance.commands().submit(new WorldCommand() {
            @Override
            public int blockCost() {
                return 0;
            }

            @Override
            public WorldCommandTarget target() {
                return WorldCommandTarget.GLOBAL;
            }

            @Override
            public void execute() {
                World world = Bukkit.getWorld(instance.instanceId());
                if (world == null) {
                    return;
                }
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                        "execute in " + world.getKey() + " run " + command);
            }
        });
    }

    private void applyScore(FlowActionDef action, UUID playerId) {
        ScoreTracker tracker = score;
        if (tracker == null) {
            anchor("add_score ignored | instance=" + instance.instanceId() + " | reason=score_tracker_absent");
            return;
        }
        ScoreTracker.Stat stat = switch (action.param("stat", "damage").trim().toLowerCase(Locale.ROOT)) {
            case "kills" -> ScoreTracker.Stat.KILLS;
            case "heal" -> ScoreTracker.Stat.HEAL;
            case "death" -> ScoreTracker.Stat.DEATH;
            case "defense" -> ScoreTracker.Stat.DEFENSE;
            default -> ScoreTracker.Stat.DAMAGE;
        };
        double amount = action.paramDouble("amount", 1.0D);
        for (UUID target : targetsOf(playerId, flag(action, "all", false))) {
            tracker.add(instance.instanceId(), target, stat, amount);
            fireTrigger(TriggerType.onScoreUpdate, scoreContext(target));
        }
    }

    private void submitTeleportAll(FlowActionDef action) {
        FlowPoint point = new FlowPoint(
                action.paramDouble("x", 0.0D),
                action.paramDouble("y", 64.0D),
                action.paramDouble("z", 0.0D),
                (float) action.paramDouble("yaw", 0.0D),
                (float) action.paramDouble("pitch", 0.0D));
        for (UUID target : targetsOf(null, true)) {
            submitTeleport(target, point);
        }
    }

    private void applyEffectList(UUID playerId, List<String> effects) {
        if (playerId == null || effects.isEmpty()) {
            return;
        }
        List<String> specs = List.copyOf(effects);
        instance.commands().submit(entityCommand(playerId, player -> applyEffectSpecs(player, specs)));
    }

    private void clearEffectList(UUID playerId, List<String> effects) {
        if (playerId == null || effects.isEmpty()) {
            return;
        }
        List<String> specs = List.copyOf(effects);
        instance.commands().submit(entityCommand(playerId, player -> removeEffectSpecs(player, specs)));
    }

    private void applyHeal(UUID playerId, double amount) {
        if (playerId == null || amount <= 0.0D) {
            return;
        }
        instance.commands().submit(entityCommand(playerId, player -> player.heal(amount)));
    }

    private void applyShield(UUID playerId, double amount) {
        if (playerId == null || amount <= 0.0D) {
            return;
        }
        instance.commands().submit(entityCommand(playerId, player -> grantAbsorption(player, amount)));
    }

    private void applyEffectSpecs(Player player, List<String> effects) { new FlowRuntimeDelegate(this).applyEffectSpecs(player, effects); }

    private void removeEffectSpecs(Player player, List<String> effects) { new FlowRuntimeDelegate(this).removeEffectSpecs(player, effects); }

    void submitHint(UUID playerId, String text, String channel) {
        List<UUID> audience = audienceOf(playerId);
        if (audience.isEmpty()) {
            return;
        }
        Component component = MiniMessages.parse(text);
        for (UUID memberId : audience) {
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
                    return memberId;
                }

                @Override
                public void execute() {
                    Player player = Bukkit.getPlayer(memberId);
                    if (player == null) {
                        return;
                    }
                    showHint(player, component, channel);
                }
            });
        }
    }

    private void showHint(Player player, Component component, String channel) { new FlowRuntimeDelegate(this).showHint(player, component, channel); }

    private void submitMessage(UUID playerId, String key, String channel) {
        if (key.isEmpty()) {
            return;
        }
        List<UUID> audience = audienceOf(playerId);
        if (audience.isEmpty()) {
            return;
        }
        for (UUID memberId : audience) {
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
                    return memberId;
                }

                @Override
                public void execute() {
                    Player player = Bukkit.getPlayer(memberId);
                    if (player == null) {
                        return;
                    }
                    messages.send(player, key, Map.of());
                }
            });
        }
    }

    private List<UUID> audienceOf(UUID playerId) { return new FlowRuntimeDelegate(this).audienceOf(playerId); }

    private void submitConsoleCommand(String commandLine) {
        if (commandLine.isBlank()) {
            return;
        }
        instance.commands().submit(new WorldCommand() {
            @Override
            public int blockCost() {
                return 0;
            }

            @Override
            public WorldCommandTarget target() {
                return WorldCommandTarget.GLOBAL;
            }

            @Override
            public void execute() {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), commandLine);
            }
        });
    }

    private void submitTeleport(UUID playerId, FlowPoint point) {
        if (playerId == null || point == null) {
            return;
        }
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
                World world = Bukkit.getWorld(instance.instanceId());
                if (player == null || world == null) {
                    return;
                }
                teleportPermit.accept(playerId);
                player.teleportAsync(new Location(world, point.x(), point.y(), point.z(),
                        point.yaw(), point.pitch()));
            }
        });
    }

    private void submitFx(FlowActionDef action) {
        instance.commands().submit(new WorldCommand() {
            @Override
            public int blockCost() {
                return 0;
            }

            @Override
            public WorldCommandTarget target() {
                return WorldCommandTarget.LOCATION;
            }

            @Override
            public String worldName() {
                return instance.instanceId();
            }

            @Override
            public double[] anchor() {
                World world = Bukkit.getWorld(instance.instanceId());
                if (world == null) {
                    return null;
                }
                Location spawn = world.getSpawnLocation();
                return new double[] {spawn.getX(), spawn.getY(), spawn.getZ()};
            }

            @Override
            public void execute() {
                World world = Bukkit.getWorld(instance.instanceId());
                if (world == null) {
                    return;
                }
                String sound = action.param("sound", "");
                if (!sound.isBlank()) {
                    Sound resolved = SoundParser.resolve(sound);
                    if (resolved != null) {
                        world.playSound(world.getSpawnLocation(), resolved, 1.0F, 1.0F);
                    }
                }
                String particle = action.param("particle", "");
                if (!particle.isBlank()) {
                    try {
                        Particle type = Particle.valueOf(particle.toUpperCase(Locale.ROOT));
                        Location spawn = world.getSpawnLocation();
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                                "execute in " + world.getKey() + " run particle " + type.getKey()
                                        + " " + spawn.getX() + " " + spawn.getY() + " " + spawn.getZ()
                                        + " 0 0 0 0 20 force");
                    } catch (IllegalArgumentException ignored) {
                        FailureRecorder.recordIgnoredFailure("EmakiDungeon", "FlowRuntime.java#2", ignored);
                    }
                }
            }
        });
    }

    void submitSetBlock(UUID playerId, FlowModules.BlockStateTarget target) {
        if (target == null || target.blockData().isBlank()) {
            return;
        }
        FlowPoint point = target.point();
        instance.commands().submit(new WorldCommand() {
            @Override
            public int blockCost() {
                return 1;
            }

            @Override
            public WorldCommandTarget target() {
                return WorldCommandTarget.LOCATION;
            }

            @Override
            public String worldName() {
                return instance.instanceId();
            }

            @Override
            public double[] anchor() {
                return new double[] {point.x(), point.y(), point.z()};
            }

            @Override
            public void execute() {
                World world = Bukkit.getWorld(instance.instanceId());
                if (world == null) {
                    return;
                }
                var blockData = Bukkit.createBlockData(target.blockData());
                world.getBlockAt((int) Math.floor(point.x()),
                        (int) Math.floor(point.y()),
                        (int) Math.floor(point.z())).setBlockData(blockData, false);
            }
        });
    }

    private String replacePlayer(String commandLine, UUID playerId) { return new FlowRuntimeDelegate(this).replacePlayer(commandLine, playerId); }
}
