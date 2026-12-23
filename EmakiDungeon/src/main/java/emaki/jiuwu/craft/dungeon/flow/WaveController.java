package emaki.jiuwu.craft.dungeon.flow;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.dungeon.config.DungeonConfig;
import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;
import emaki.jiuwu.craft.dungeon.instance.InstanceState;
import emaki.jiuwu.craft.dungeon.instance.WorldCommand;
import emaki.jiuwu.craft.dungeon.instance.WorldCommandTarget;
import emaki.jiuwu.craft.dungeon.script.ScriptRuntimeManager;
import emaki.jiuwu.craft.dungeon.trigger.TriggerType;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import org.bukkit.attribute.Attribute;

public final class WaveController {

    private static final NamespacedKey NO_DROP_KEY = new NamespacedKey("emakidungeon", "no_drop");

    private static final class WaveRuntime {

        private final AtomicInteger alive = new AtomicInteger();
        private final Set<UUID> living = ConcurrentHashMap.newKeySet();
        private volatile int currentWave;
    }

    private final Plugin plugin;
    private final EmakiScheduling dispatcher;
    private final DungeonInstance instance;
    private final MobSource mobSource;
    private final DebugLoggerAccess debug;
    private final Function<String, DungeonConfig> configOf;

    private final Map<String, WaveRuntime> waves = new ConcurrentHashMap<>();
    private final Map<UUID, MobOrigin> origins = new ConcurrentHashMap<>();
    private final Set<String> bossesSpawned = ConcurrentHashMap.newKeySet();

    private volatile BiConsumer<String, Integer> waveStartListener;
    private volatile BiConsumer<String, String> gateOpenListener;
    private volatile Consumer<String> roomListener;
    private volatile ScriptRuntimeManager scriptTrigger;

    public void bindTriggerSink(ScriptRuntimeManager scriptTrigger) {
        this.scriptTrigger = scriptTrigger;
    }

    private void fireTrigger(TriggerType type,
            Map<String, String> context) {
        if (scriptTrigger != null) {
            scriptTrigger.fireTrigger(type, instance.instanceId(), instance.dungeonId(), context);
        }
    }

    public WaveController(Plugin plugin,
            EmakiScheduling dispatcher,
            DungeonInstance instance,
            MobSource mobSource,
            DebugLoggerAccess debug,
            Function<String, DungeonConfig> configOf) {
        this.plugin = plugin;
        this.dispatcher = dispatcher;
        this.instance = instance;
        this.mobSource = mobSource;
        this.debug = debug;
        this.configOf = configOf;
    }

    private double mobMultiplier() {
        if (configOf == null) {
            return 1.0D;
        }
        DungeonConfig config = configOf.apply(instance.dungeonId());
        return config == null ? 1.0D : config.mobMultiplier(instance.difficulty());
    }

    private void applyDifficultyTuning(LivingEntity entity) {
        double multiplier = mobMultiplier();
        if (multiplier == 1.0D || entity == null) {
            return;
        }
        var maxHealth = entity.getAttribute(Attribute.MAX_HEALTH);
        if (maxHealth != null) {
            double boosted = maxHealth.getValue() * multiplier;
            maxHealth.setBaseValue(boosted);
            entity.setHealth(Math.min(boosted, entity.getHealth() * multiplier));
        }
        var attackDamage = entity.getAttribute(Attribute.ATTACK_DAMAGE);
        if (attackDamage != null) {
            attackDamage.setBaseValue(attackDamage.getValue() * multiplier);
        }
    }

    public void bindListeners(BiConsumer<String, Integer> waveStartListener,
            BiConsumer<String, String> gateOpenListener,
            Consumer<String> roomListener) {
        this.waveStartListener = waveStartListener;
        this.gateOpenListener = gateOpenListener;
        this.roomListener = roomListener;
    }

    public boolean spawnWave(FlowRuntime runtime, String spawnId, int waveIndex) {
        FlowModules.SpawnPointModuleDef spawnPoint = runtime.definition().spawnPoints().get(spawnId);
        if (spawnPoint == null || waveIndex < 0 || waveIndex >= spawnPoint.waves().size()) {
            return false;
        }
        FlowModules.WaveDef wave = spawnPoint.waves().get(waveIndex);
        WaveRuntime waveRuntime = waves.computeIfAbsent(spawnId, key -> new WaveRuntime());
        waveRuntime.currentWave = waveIndex;
        if (waveStartListener != null) {
            waveStartListener.accept(spawnId, waveIndex);
        }
        debug.logRaw("dungeon", (UUID) null, "wave start | spawn=" + spawnId + " | wave=" + waveIndex);
        int order = 0;
        for (FlowModules.MobSpawnRef ref : wave.mobs()) {
            for (int i = 0; i < ref.count(); i++) {
                int delayTicks = Math.max(0, order) * Math.max(1, wave.intervalTicks());
                scheduleSpawn(runtime, spawnId, waveIndex, wave.dropLoot(),
                        spawnPoint.point(), ref, delayTicks, waveRuntime);
                order++;
            }
        }
        return true;
    }

    private void scheduleSpawn(FlowRuntime runtime, String spawnId, int waveIndex, boolean dropLoot,
            FlowPoint point, FlowModules.MobSpawnRef ref, int delayTicks, WaveRuntime waveRuntime) {
        String mobId = resolveMobId(ref);
        if (mobId == null) {
            logSourceMismatch(ref);
            return;
        }
        boolean scheduled = runtime.scheduleGlobal(delayTicks, "波次生成 " + spawnId, () -> {
            if (instance.state() != InstanceState.RUNNING) {
                return;
            }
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
                    return new double[] {point.x(), point.y(), point.z()};
                }

                @Override
                public void execute() {
                    if (!runtime.allowSpawn(point)) {
                        debug.logRaw("dungeon", (UUID) null,
                                "wave spawn blocked | spawn=" + spawnId + " | reason=mob_cap_reached | retry_ticks=20");
                        scheduleSpawn(runtime, spawnId, waveIndex, dropLoot, point, ref, 20, waveRuntime);
                        return;
                    }
                    MobSource.SpawnResult result = mobSource.spawn(instance.instanceId(), point, mobId, 1);
                    if (!result.success()) {
                        return;
                    }
                    for (LivingEntity entity : result.spawned()) {
                        applyDifficultyTuning(entity);
                        if (!dropLoot) {
                            entity.getPersistentDataContainer().set(NO_DROP_KEY,
                                    PersistentDataType.BYTE, (byte) 1);
                        }
                        waveRuntime.living.add(entity.getUniqueId());
                        waveRuntime.alive.incrementAndGet();
                        origins.put(entity.getUniqueId(), new MobOrigin(spawnId, waveIndex,
                                ref.boss() ? ref.mobId() : null));
                        runtime.applyMobModifiers(entity);
                        fireMobSpawn(entity, mobId, spawnId, waveIndex);
                    }
                }
            });
        });
        if (!scheduled) {
            debug.logRaw("dungeon", (UUID) null,
                    "wave spawn aborted | spawn=" + spawnId + " | reason=调度被拒绝");
        }
    }

    public MobOrigin originOf(UUID entityId) {
        return entityId == null ? null : origins.get(entityId);
    }

    public boolean spawnSingle(String mobId, FlowPoint point, int count) {
        if (mobId == null || mobId.isBlank() || point == null || count <= 0) {
            return false;
        }
        if (instance.state() != InstanceState.RUNNING) {
            return false;
        }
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
                return new double[] {point.x(), point.y(), point.z()};
            }

            @Override
            public void execute() {
                FlowRuntime runtime = instance.flowRuntime();
                if (runtime != null && !runtime.allowSpawn(point)) {
                    debug.logRaw("dungeon", (UUID) null,
                            "single spawn blocked | mob=" + mobId + " | reason=mob_cap_reached");
                    return;
                }
                MobSource.SpawnResult result = mobSource.spawn(instance.instanceId(), point, mobId, count);
                for (LivingEntity entity : result.spawned()) {
                    applyDifficultyTuning(entity);
                    origins.put(entity.getUniqueId(), new MobOrigin("", -1, null));
                    if (runtime != null) {
                        runtime.applyMobModifiers(entity);
                    }
                    fireMobSpawn(entity, mobId, "", -1);
                }
            }
        });
        return true;
    }

    private void fireMobSpawn(LivingEntity entity, String mobId, String spawnId, int waveIndex) {
        Location location = entity.getLocation();
        Map<String, String> context = new LinkedHashMap<>();
        context.put("mobId", mobId);
        context.put("source", MobIdentity.sourceOf(mobId));
        context.put("spawnId", spawnId == null ? "" : spawnId);
        context.put("wave", waveIndex < 0 ? "" : String.valueOf(waveIndex));
        context.put("x", format(location.getX()));
        context.put("y", format(location.getY()));
        context.put("z", format(location.getZ()));
        fireTrigger(TriggerType.onMobSpawn, context);
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    public void onMobDeath(UUID entityId) {
        if (entityId == null) {
            return;
        }
        MobOrigin origin = origins.remove(entityId);
        if (origin == null) {
            return;
        }
        FlowRuntime runtime = instance.flowRuntime();
        if (origin.bossId() != null && !origin.bossId().isEmpty() && runtime != null) {
            runtime.setFact(Facts.bossKilled(origin.bossId()), true);
            debug.logRaw("dungeon", (UUID) null, "boss killed | boss=" + origin.bossId());
            fireTrigger(TriggerType.onBossKill,
                    Map.of("bossId", origin.bossId()));
        }
        settleWave(entityId, origin, runtime);
    }

    public void onMobRemoved(UUID entityId) {
        if (entityId == null) {
            return;
        }
        MobOrigin origin = origins.remove(entityId);
        if (origin == null) {
            return;
        }
        settleWave(entityId, origin, instance.flowRuntime());
    }

    private void settleWave(UUID entityId, MobOrigin origin, FlowRuntime runtime) {
        if (origin.waveIndex() < 0) {
            return;
        }
        WaveRuntime waveRuntime = waves.get(origin.spawnId());
        if (waveRuntime == null) {
            return;
        }
        waveRuntime.living.remove(entityId);
        if (waveRuntime.alive.decrementAndGet() > 0) {
            return;
        }
        if (waveRuntime.currentWave != origin.waveIndex()) {
            return;
        }
        if (runtime == null) {
            return;
        }
        FlowModules.SpawnPointModuleDef spawnPoint = runtime.definition().spawnPoints().get(origin.spawnId());
        if (spawnPoint == null) {
            return;
        }
        int nextWave = origin.waveIndex() + 1;
        if (nextWave < spawnPoint.waves().size()) {
            spawnWave(runtime, origin.spawnId(), nextWave);
            return;
        }
        runtime.setFact(Facts.waveCleared(origin.spawnId()), true);
        debug.logRaw("dungeon", (UUID) null, "wave clear | spawn=" + origin.spawnId());
        fireTrigger(TriggerType.onWaveClear, Map.of(
                "spawnId", origin.spawnId(),
                "wave", String.valueOf(origin.waveIndex())));
    }

    public void syncBossPoints(FlowRuntime runtime) {
        ConditionEvaluator.EvalContext context = new ConditionEvaluator.EvalContext(null, runtime.factsView());
        for (FlowModules.SpawnPointModuleDef spawnPoint : runtime.definition().spawnPoints().values()) {
            if (!isBossForm(spawnPoint)) {
                continue;
            }
            String bossKey = spawnPoint.head().id();
            if (!spawnPoint.head().enabled() || bossesSpawned.contains(bossKey)) {
                continue;
            }
            if (!runtime.adjudicator().evaluator().evaluateAll(spawnPoint.conditions(), "AND", context)) {
                continue;
            }
            if (runtime.adjudicator().counter().check(spawnPoint.head(), null)
                    != TriggerCounter.ExhaustedTier.NONE) {
                continue;
            }
            if (!runtime.adjudicator().counter().consume(spawnPoint.head(), null)) {
                continue;
            }
            bossesSpawned.add(bossKey);
            spawnBoss(runtime, spawnPoint);
        }
    }

    static boolean isBossForm(FlowModules.SpawnPointModuleDef spawnPoint) {
        if (spawnPoint == null || !spawnPoint.trigger().once() || spawnPoint.waves().size() != 1) {
            return false;
        }
        List<FlowModules.MobSpawnRef> mobs = spawnPoint.waves().get(0).mobs();
        return mobs.size() == 1 && mobs.get(0).boss();
    }

    static String resolveMobId(FlowModules.MobSpawnRef ref) {
        if (ref == null || ref.mobId() == null || ref.mobId().isBlank()) {
            return null;
        }
        String source = ref.source() == null ? MobIdentity.SOURCE_VANILLA : ref.source();
        String rawId = ref.mobId();
        int separator = rawId.indexOf(':');
        if (separator <= 0) {
            return MobIdentity.SOURCE_VANILLA.equals(source)
                    ? rawId
                    : MobIdentity.prefixed(source, rawId);
        }
        String prefix = rawId.substring(0, separator);
        if (!source.equals(prefix)) {
            return null;
        }
        return MobIdentity.SOURCE_VANILLA.equals(source) ? rawId.substring(separator + 1) : rawId;
    }

    private void logSourceMismatch(FlowModules.MobSpawnRef ref) {
        String source = ref == null || ref.source() == null
                ? MobIdentity.SOURCE_VANILLA
                : ref.source();
        String mobId = ref == null || ref.mobId() == null ? "" : ref.mobId();
        debug.log("dungeon", (UUID) null, "mob_spawn_failed", Map.of(
                "source", source,
                "mobId", mobId,
                "reason", "source_prefix_mismatch"));
    }

    private void spawnBoss(FlowRuntime runtime, FlowModules.SpawnPointModuleDef spawnPoint) {
        FlowModules.WaveDef wave = spawnPoint.waves().get(0);
        FlowModules.MobSpawnRef ref = wave.mobs().get(0);
        String mobId = resolveMobId(ref);
        if (mobId == null) {
            logSourceMismatch(ref);
            return;
        }
        FlowPoint point = spawnPoint.point();
        dispatcher.runGlobal(plugin, () -> submitBoss(runtime, spawnPoint, wave, ref, mobId, point));
    }

    private void submitBoss(FlowRuntime runtime, FlowModules.SpawnPointModuleDef spawnPoint,
            FlowModules.WaveDef wave, FlowModules.MobSpawnRef ref, String mobId, FlowPoint point) {
        if (instance.state() != InstanceState.RUNNING || runtime == null || !runtime.running) {
            return;
        }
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
                return new double[] {point.x(), point.y(), point.z()};
            }

            @Override
            public void execute() {
                if (!runtime.allowSpawn(point)) {
                    debug.logRaw("dungeon", (UUID) null,
                            "boss spawn blocked | boss=" + ref.mobId() + " | reason=mob_cap_reached | retry_ticks=20");
                    dispatcher.runGlobalLater(plugin,
                            () -> submitBoss(runtime, spawnPoint, wave, ref, mobId, point), 20L);
                    return;
                }
                MobSource.SpawnResult result =
                        mobSource.spawn(instance.instanceId(), point, mobId, 1);
                for (LivingEntity entity : result.spawned()) {
                    applyDifficultyTuning(entity);
                    if (!wave.dropLoot()) {
                        entity.getPersistentDataContainer().set(NO_DROP_KEY,
                                PersistentDataType.BYTE, (byte) 1);
                    }
                    origins.put(entity.getUniqueId(),
                            new MobOrigin(spawnPoint.spawnId(), -1, ref.mobId()));
                    runtime.applyMobModifiers(entity);
                    fireMobSpawn(entity, mobId, spawnPoint.spawnId(), -1);
                }
                debug.logRaw("dungeon", (UUID) null,
                        "boss spawned | boss=" + ref.mobId());
                fireTrigger(TriggerType.onBossSpawn,
                        Map.of("bossId", ref.mobId()));
            }
        });
    }

    public static boolean hasNoDrop(LivingEntity entity) {
        return entity != null && entity.getPersistentDataContainer()
                .has(NO_DROP_KEY, PersistentDataType.BYTE);
    }

    public void notifyRoomEntered(String roomId) {
        if (roomListener != null) {
            roomListener.accept(roomId);
        }
    }

    public void notifyGateOpened(String gateId, String condition) {
        if (gateOpenListener != null) {
            gateOpenListener.accept(gateId, condition);
        }
    }

    public void clear() {
        waves.clear();
        origins.clear();
        bossesSpawned.clear();
    }
}
