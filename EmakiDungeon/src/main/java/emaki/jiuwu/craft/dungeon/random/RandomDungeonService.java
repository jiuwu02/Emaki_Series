package emaki.jiuwu.craft.dungeon.random;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapView;
import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.debug.FailureRecorder;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.dungeon.editor.PlayerDomain;
import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;
import emaki.jiuwu.craft.dungeon.instance.InstanceState;
import emaki.jiuwu.craft.dungeon.instance.WorldCommandQueue;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceRegistry;
import emaki.jiuwu.craft.dungeon.random.build.BuildPipeline;
import emaki.jiuwu.craft.dungeon.random.build.BuildValidator;
import emaki.jiuwu.craft.dungeon.random.build.WorldBootstrap;
import emaki.jiuwu.craft.dungeon.random.config.RandomConfig;
import emaki.jiuwu.craft.dungeon.random.gen.Assigner;
import emaki.jiuwu.craft.dungeon.random.gen.GenerationFingerprint;
import emaki.jiuwu.craft.dungeon.random.gen.Seeds;
import emaki.jiuwu.craft.dungeon.random.gen.Topology;
import emaki.jiuwu.craft.dungeon.random.gen.TopologyFactory;
import emaki.jiuwu.craft.dungeon.random.layout.Bake;
import emaki.jiuwu.craft.dungeon.random.layout.ConstraintLayoutEngine;
import emaki.jiuwu.craft.dungeon.random.layout.Placement;
import emaki.jiuwu.craft.dungeon.random.layout.Transforms;
import emaki.jiuwu.craft.dungeon.random.layout.Placement.Layout;
import emaki.jiuwu.craft.dungeon.random.layout.Placement.RoomPlacement;
import emaki.jiuwu.craft.dungeon.random.lifecycle.InstanceStore;
import emaki.jiuwu.craft.dungeon.random.lifecycle.RandomInstance;
import emaki.jiuwu.craft.dungeon.random.lifecycle.RandomInstanceState;
import emaki.jiuwu.craft.dungeon.random.map.TreasureMapService;
import emaki.jiuwu.craft.dungeon.random.model.TemplateMeta;
import emaki.jiuwu.craft.dungeon.random.model.TemplateModel;
import emaki.jiuwu.craft.dungeon.random.nbt.StructureNbt;
import emaki.jiuwu.craft.dungeon.random.template.CaptureService;
import emaki.jiuwu.craft.dungeon.random.template.TemplateStore;
import emaki.jiuwu.craft.dungeon.type.DungeonTypeRegistry;
import emaki.jiuwu.craft.dungeon.world.PlayerTeleports;
import emaki.jiuwu.craft.dungeon.world.WorldDisposer;
import emaki.jiuwu.craft.dungeon.world.WorldFolders;
import emaki.jiuwu.craft.dungeon.world.WorldNames;

public final class RandomDungeonService {

    public record Result(boolean ok, String messageKey, Map<String, String> params) {

        public static Result fail(String key, Map<String, String> params) {
            return new Result(false, key, params);
        }

        public static Result ok(String key, Map<String, String> params) {
            return new Result(true, key, params);
        }
    }

    public static final String GENERATOR_ID = "constraint";
    public static final int GENERATOR_VERSION = 1;
    private static final int ALLOCATION_LIMIT = 16;

    public record Generated(Layout layout, Topology topology,
            String layoutHash, String templatePoolHash, String generatorId, int algorithmVersion) {
    }

    private static final int PREVIEW_SEED_RETRIES = 64;
    private static final ConstraintLayoutEngine.Trace LEGACY_REPLAY_TRACE = new ConstraintLayoutEngine.Trace() {
    };

    private record TemplatePool(Map<String, TemplateMeta> metas, Map<String, StructureNbt.StructureData> templates) {
        private static final TemplatePool EMPTY = new TemplatePool(Map.of(), Map.of());
    }

    private record SearchInput(RandomConfig config, TemplatePool pool, int roomCount, RandomConfig.Limits limits,
            List<Assigner.TemplateOption> options, List<Assigner.MandatoryRule> rules) {
        private SearchInput(RandomConfig config, TemplatePool pool, int roomCount) {
            this(config, pool, roomCount, config.limits(), templateOptions(pool.metas(), config), mandatoryRules(config));
        }

        private ConstraintLayoutEngine.Result search(long seed, boolean legacy, BooleanSupplier cancelled,
                Consumer<String> trace) {
            ConstraintLayoutEngine.Trace observer = legacy && trace == null ? LEGACY_REPLAY_TRACE : traceFor(seed, trace);
            return new ConstraintLayoutEngine().generate(Seeds.derive(seed).layout(), roomCount,
                    pool.metas(), options, rules, config, limits, 64, observer, legacy, cancelled);
        }
    }

    private static final class Preview {
        private final Player player;
        private final String worldName;
        private final Location origin;
        private final PlayerDomain.State domain;
        private volatile TaskToken build = TaskToken.UNAVAILABLE;
        private CompletableFuture<Boolean> arrival;
        private volatile boolean leaving;

        private Preview(Player player, String worldName, Location origin, PlayerDomain.State domain) {
            this.player = player;
            this.worldName = worldName;
            this.origin = origin;
            this.domain = domain;
        }

        private boolean containsPlayer() {
            World world = player.getWorld();
            return world != null && worldName.equals(world.getName());
        }
    }

    private final JavaPlugin plugin;
    private final EmakiScheduling dispatcher;
    private final MessageAccess messages;
    private final File dataFolder;
    private final File worldContainer;
    private final WorldDisposer disposer;
    private final InstanceRegistry registry;
    private final Function<DungeonInstance, emaki.jiuwu.craft.dungeon.flow.FlowRuntime> flowFactory;
    private final Consumer<DungeonInstance> registerHook;
    private final WorldNames worldNames;

    private final CaptureService captureService;
    private final InstanceStore instanceStore;
    private final TreasureMapService mapService = new TreasureMapService();
    private final Map<String, RandomInstance> instances = new ConcurrentHashMap<>();
    private final Map<UUID, Preview> previews = new ConcurrentHashMap<>();
    private final Map<RandomInstance, TaskToken> builds = new ConcurrentHashMap<>();
    private volatile PlayerDomain domains;
    private final Map<String, TemplateStore> stores = new ConcurrentHashMap<>();
    private final Map<String, TemplatePool> poolsByDungeon = new ConcurrentHashMap<>();
    private final LayoutJobs jobs = new LayoutJobs();
    private TaskToken resultsTask = TaskToken.UNAVAILABLE;

    private final Map<String, RandomConfig> configs = new ConcurrentHashMap<>();
    private final Map<String, CachedRoomBounds> roomBoundsByInstance = new ConcurrentHashMap<>();
    private volatile List<String> configErrors = List.of();
    private volatile Function<String, emaki.jiuwu.craft.dungeon.config.DungeonConfig> configOf;
    private volatile RandomConfig.Limits globalLimits = RandomConfig.Limits.defaults();
    private volatile int previewMaxCopies = 9;
    private TaskToken sweepTask = TaskToken.UNAVAILABLE;

    private record RoomBounds(int nodeId, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
    }

    private record CachedRoomBounds(Layout layout, List<RoomBounds> rooms) {
    }

    public void bindConfigOf(Function<String, emaki.jiuwu.craft.dungeon.config.DungeonConfig> configOf) {
        this.configOf = configOf;
    }

    public void bindGlobalLimits(RandomConfig.Limits limits) {
        if (limits != null) {
            this.globalLimits = limits;
        }
    }

    public void bindPreviewMaxCopies(int maxCopies) {
        this.previewMaxCopies = Math.max(1, maxCopies);
    }

    public int previewMaxCopies() {
        return previewMaxCopies;
    }

    private volatile DebugLoggerAccess debugLogger;
    private volatile Supplier<Boolean> debugEnabled;

    public void bindDebug(DebugLoggerAccess logger, Supplier<Boolean> enabled) {
        this.debugLogger = logger;
        this.debugEnabled = enabled;
    }

    public void bindDomains(PlayerDomain domains) {
        this.domains = domains;
    }

    public RandomDungeonService(JavaPlugin plugin, EmakiScheduling dispatcher, MessageAccess messages,
            File dataFolder, File worldContainer, WorldDisposer disposer, InstanceRegistry registry,
            WorldNames worldNames,
            Function<DungeonInstance, emaki.jiuwu.craft.dungeon.flow.FlowRuntime> flowFactory,
            Consumer<DungeonInstance> registerHook) {
        this.plugin = plugin;
        this.dispatcher = dispatcher;
        this.messages = messages;
        this.dataFolder = dataFolder;
        this.worldContainer = worldContainer;
        this.disposer = disposer;
        this.registry = registry;
        this.worldNames = worldNames;
        this.flowFactory = flowFactory;
        this.registerHook = registerHook;
        this.captureService = new CaptureService(this::storeOf);
        this.instanceStore = new InstanceStore(dataFolder);
    }

    public void loadAll() {
        reloadConfig();
        reloadTemplates();
        resultsTask = dispatcher.runGlobalTimer(plugin, jobs::drain, 1L, 1L);
        sweepTask = dispatcher.runGlobalTimer(plugin, this::sweep, 10L, 10L);
    }

    public void shutdown() {
        jobs.close();
        resultsTask.cancel();
        sweepTask.cancel();
        for (Preview preview : List.copyOf(previews.values())) {
            discardPreview(preview);
        }
        for (String instanceId : List.copyOf(instances.keySet())) {
            stop(instanceId);
        }
        roomBoundsByInstance.clear();
    }

    public void onQuit(Player player) {
        UUID owner = player.getUniqueId();
        jobs.cancel(owner);
        Preview preview = previews.get(owner);
        if (preview != null && preview.player == player) {
            discardPreview(preview);
        }
    }

    public void reloadConfig() {
        configs.clear();
        List<String> errors = new ArrayList<>();
        for (String dungeonId : dungeonIds()) {
            File file = new File(new File(new File(dataFolder, "world"), dungeonId), "config.yml");
            YamlSection root = YamlFiles.load(file);
            if (root == null || root.getSection(RandomConfig.SECTION) == null) {
                errors.add(dungeonId + ": " + RandomConfig.SECTION + " 段缺失");
                messages.warning(LogTag.CONFIG, "console.random_config_section_missing",
                        Map.of("dungeon", dungeonId));
                continue;
            }
            RandomConfig.Loaded loaded = RandomConfig.parse(root);
            if (loaded.valid()) {
                loaded.config().bindLimits(globalLimits);
                configs.put(dungeonId, loaded.config());
            } else {
                for (String error : loaded.errors()) {
                    errors.add(dungeonId + ": " + error);
                    messages.warning(LogTag.CONFIG, "console.random_config_section_invalid",
                            Map.of("dungeon", dungeonId, "error", error));
                }
            }
        }
        configErrors = List.copyOf(errors);
    }

    public RandomConfig configFor(String dungeonId) {
        return dungeonId == null ? null : configs.get(dungeonId);
    }

    public void reloadConfigFor(String dungeonId) {
        if (dungeonId == null || dungeonId.isBlank()) {
            return;
        }
        File file = new File(new File(new File(dataFolder, "world"), dungeonId), "config.yml");
        YamlSection root = YamlFiles.load(file);
        if (root == null || root.getSection(RandomConfig.SECTION) == null) {
            configs.remove(dungeonId);
            return;
        }
        RandomConfig.Loaded loaded = RandomConfig.parse(root);
        if (loaded.valid()) {
            loaded.config().bindLimits(globalLimits);
            configs.put(dungeonId, loaded.config());
        } else {
            configs.remove(dungeonId);
            for (String error : loaded.errors()) {
                messages.warning(LogTag.CONFIG, "console.random_config_section_invalid",
                        Map.of("dungeon", dungeonId, "error", error));
            }
        }
    }

    public void reloadTemplates() {
        List<String> ids = dungeonIds();
        poolsByDungeon.keySet().retainAll(ids);
        for (String dungeonId : ids) {
            reloadTemplates(dungeonId);
        }
    }

    public void reloadTemplates(String dungeonId) {
        TemplateStore store = storeOf(dungeonId);
        Map<String, TemplateMeta> dungeonMetas = new LinkedHashMap<>();
        Map<String, StructureNbt.StructureData> dungeonTemplates = new LinkedHashMap<>();
        for (String id : store.ids()) {
            TemplateMeta meta = store.loadMeta(id);
            if (meta == null) {
                continue;
            }
            dungeonMetas.put(id, meta);
            StructureNbt.StructureData data = store.loadTemplate(id);
            if (data != null) {
                dungeonTemplates.put(id, data);
            }
        }
        poolsByDungeon.put(dungeonId, new TemplatePool(Map.copyOf(dungeonMetas), Map.copyOf(dungeonTemplates)));
    }

    public List<String> configErrors() {
        return configErrors;
    }

    public CaptureService captures() {
        return captureService;
    }

    public TemplateStore storeOf(String dungeonId) {
        return stores.computeIfAbsent(dungeonId,
                id -> TemplateStore.forDungeon(dataFolder, id));
    }

    public List<String> dungeonIds() {
        File root = new File(dataFolder, "world");
        File[] children = root.listFiles(File::isDirectory);
        List<String> ids = new ArrayList<>();
        if (children != null) {
            for (File child : children) {
                if (new File(child, "config.yml").isFile()) {
                    ids.add(child.getName());
                }
            }
        }
        ids.sort(String::compareTo);
        return ids;
    }

    public Map<String, TemplateMeta> templateMetas(String dungeonId) {
        return poolOf(dungeonId).metas();
    }

    private TemplatePool poolOf(String dungeonId) {
        return poolsByDungeon.getOrDefault(dungeonId, TemplatePool.EMPTY);
    }

    public List<RandomInstance> instances() {
        return new ArrayList<>(instances.values());
    }

    public RandomInstance instanceOf(String instanceId) {
        return instances.get(instanceId);
    }

    private interface Search {
        Supplier<Result> run(BooleanSupplier cancelled, Consumer<String> trace);
    }

    private Result submit(Player player, boolean create, Search search, Consumer<Result> reply) {
        if (resultsTask.cancelled()) {
            return LayoutJobs.busy();
        }
        UUID owner = player.getUniqueId();
        PlayerDomain.State domain = domainOf(owner);
        DebugLoggerAccess logger = traceLogger();
        int limit = Math.min(globalLimits.concurrentInstances(), 20);
        return jobs.submit(owner, limit, create ? this::activeInstances : null, cancelled -> {
            List<String> traces = new ArrayList<>();
            Supplier<Result> finish = search.run(cancelled, logger == null ? null : line -> {
                if (traces.size() < 8) {
                    traces.add(line);
                }
            });
            return () -> {
                if (jobs.closed() || !plugin.isEnabled() || Bukkit.getPlayer(owner) != player
                        || domainOf(owner) != domain) {
                    return cancelledResult();
                }
                for (String line : traces) {
                    logger.logRaw("dungeon", (UUID) null, line);
                }
                return finish.get();
            };
        }, result -> forPlayer(player, () -> reply.accept(result)));
    }

    private void forPlayer(Player player, Runnable action) {
        forPlayer(player, action, () -> {});
    }

    private void forPlayer(Player player, Runnable action, Runnable unavailable) {
        if (jobs.closed() || !plugin.isEnabled()) {
            unavailable.run();
            return;
        }
        Runnable checked = () -> {
            if (!jobs.closed() && player.isOnline() && Bukkit.getPlayer(player.getUniqueId()) == player) {
                try {
                    action.run();
                } catch (RuntimeException exception) {
                    unavailable.run();
                    FailureRecorder.recordIgnoredFailure("EmakiDungeon", "random.player", exception);
                }
            } else {
                unavailable.run();
            }
        };
        if (dispatcher.ownsEntity(player)) {
            checked.run();
            return;
        }
        try {
            TaskToken token = dispatcher.runForEntity(plugin, player, checked, unavailable);
            if (token != null && token != TaskToken.UNAVAILABLE) {
                return;
            }
        } catch (RuntimeException exception) {
            FailureRecorder.recordIgnoredFailure("EmakiDungeon", "random.dispatch", exception);
        }
        try {
            TaskToken retry = dispatcher.runEntityLater(plugin, player, checked, unavailable, 1L);
            if (retry == null || retry == TaskToken.UNAVAILABLE) {
                throw new RejectedExecutionException("玩家任务调度不可用");
            }
        } catch (RuntimeException exception) {
            unavailable.run();
            FailureRecorder.recordIgnoredFailure("EmakiDungeon", "random.dispatch.retry", exception);
        }
    }

    private PlayerDomain.State domainOf(UUID owner) {
        return domains == null ? PlayerDomain.State.MAIN : domains.of(owner);
    }

    private static Result cancelledResult() {
        return Result.fail("random.search_cancelled", Map.of());
    }

    private int activeInstances() {
        int active = 0;
        for (RandomInstance instance : instances.values()) {
            if (instance.state() != RandomInstanceState.DESTROYED
                    && instance.state() != RandomInstanceState.FAILED) {
                active++;
            }
        }
        return active;
    }

    public Result createAsync(Player player, String dungeonId, int players, Long seedOverride,
            boolean test, Consumer<Result> reply) {
        if (dungeonId == null || dungeonId.isBlank()) {
            return Result.fail("random.create_no_dungeon", Map.of());
        }
        RandomConfig config = configFor(dungeonId);
        if (config == null) {
            return Result.fail("random.config_invalid", Map.of("errors",
                    dungeonId + ": " + RandomConfig.SECTION + " 段缺失或非法"));
        }
        var dungeonConfig = configOf == null ? null : configOf.apply(dungeonId);
        if (dungeonConfig == null || !DungeonTypeRegistry.RANDOM.equals(dungeonConfig.type())) {
            return Result.fail("random.not_random_type", Map.of("dungeon", dungeonId));
        }
        UUID owner = player.getUniqueId();
        PlayerDomain.State domain = domainOf(owner);
        if (test && (!domain.is(PlayerDomain.Kind.EDITING) || !dungeonId.equals(domain.dungeonId()))) {
            return cancelledResult();
        }
        TemplatePool pool = poolOf(dungeonId);
        if (pool.metas().isEmpty()) {
            return Result.fail("random.no_templates", Map.of());
        }
        if (requiresCorridorButMissing(config, pool.metas())) {
            return Result.fail("random.no_corridor_template", Map.of());
        }
        int roomCount = config.roomCountFor(players);
        long seed = seedOverride != null ? seedOverride
                : ("fixed".equals(config.seed.source()) ? config.seed.fixedValue()
                        : ThreadLocalRandom.current().nextLong());
        return submit(player, true, (cancelled, trace) -> allocate(dungeonId, seed,
                new SearchInput(config, pool, roomCount), test ? owner : null, domain, cancelled, trace), reply);
    }

    private Supplier<Result> allocate(String dungeonId, long seed, SearchInput input, UUID testPlayer,
            PlayerDomain.State domain, BooleanSupplier cancelled, Consumer<String> trace) {
        String diagnostic = "constraint-search";
        for (int allocation = 0; allocation < ALLOCATION_LIMIT; allocation++) {
            long effectiveSeed = seed + allocation;
            var attempt = input.search(effectiveSeed, false, cancelled, trace);
            if (cancelled.getAsBoolean() || "budget".equals(attempt.failure())) {
                return LayoutJobs::timeout;
            }
            if (attempt.layout() == null) {
                diagnostic = attempt.failure();
                continue;
            }
            Generated generated = describe(attempt.layout(), input.pool());
            if (cancelled.getAsBoolean()) {
                return LayoutJobs::timeout;
            }
            Bake.Result baked = Bake.bake(generated.layout(), input.pool().metas());
            return () -> startInstance(dungeonId, effectiveSeed, input, testPlayer, domain, generated, baked);
        }
        Result failure = Result.fail("random.allocation_failed", Map.of(
                "limit", String.valueOf(ALLOCATION_LIMIT), "diagnostic", diagnostic));
        return () -> failure;
    }

    private Result startInstance(String dungeonId, long seed, SearchInput input, UUID testPlayer,
            PlayerDomain.State domain, Generated generated, Bake.Result baked) {
        if (configFor(dungeonId) != input.config() || poolOf(dungeonId) != input.pool()
                || testPlayer != null && domainOf(testPlayer) != domain) {
            return cancelledResult();
        }
        String id = worldNames.next("rnd");
        RandomInstance instance = new RandomInstance(id, dungeonId, seed,
                Seeds.derive(seed), input.config().configHash, generated.topology().hash(), input.roomCount(),
                generated.generatorId(), generated.algorithmVersion(), generated.layoutHash(), generated.templatePoolHash());
        instance.testPlayer(testPlayer);
        instance.layout(generated.layout());
        instance.record("generated constraint states=" + generated.layout().attempts());
        instance.forceState(RandomInstanceState.GENERATING);
        instances.put(id, instance);
        try {
            instanceStore.save(instance);
            buildWorld(instance, baked, input, domain);
        } catch (RuntimeException exception) {
            failInstance(instance, "build_start_failed");
            throw exception;
        }
        if (instance.state() != RandomInstanceState.GENERATING) {
            return Result.fail("random.search_failed", Map.of());
        }
        return Result.ok("random.create_started", Map.of("instance", id,
                "seed", String.valueOf(seed), "rooms", String.valueOf(input.roomCount())));
    }

    private volatile String lastLayoutFailure = "";

    public String lastLayoutFailure() {
        return lastLayoutFailure;
    }

    private DebugLoggerAccess traceLogger() {
        Supplier<Boolean> enabled = debugEnabled;
        return enabled != null && Boolean.TRUE.equals(enabled.get()) ? debugLogger : null;
    }

    private static ConstraintLayoutEngine.Trace traceFor(long seed, Consumer<String> trace) {
        if (trace == null) {
            return null;
        }
        String tag = "[layout " + Long.toHexString(seed) + "]";
        return new ConstraintLayoutEngine.Trace() {
            private int choosePortCount;
            private int applyCount;
            private int undoCount;
            private final Map<String, Integer> pruneReasons = new LinkedHashMap<>();

            @Override
            public void onChoosePort(int nodeId, String typeId, String anchorId, int candidates) {
                choosePortCount++;
            }

            @Override
            public void onApply(int parentNodeId, String parentAnchor, int childNodeId,
                    String childType, String form) {
                applyCount++;
            }

            @Override
            public void onUndo(int childNodeId, String reason) {
                undoCount++;
            }

            @Override
            public void onPrune(int nodeId, String anchorId, String reason) {
                pruneReasons.merge(reason, 1, Integer::sum);
            }

            @Override
            public void onFinish(boolean success, String failure, int searchStates) {
                StringBuilder pruned = new StringBuilder();
                for (Map.Entry<String, Integer> entry : pruneReasons.entrySet()) {
                    if (pruned.length() > 0) {
                        pruned.append(", ");
                    }
                    pruned.append(entry.getKey()).append('×').append(entry.getValue());
                }
                trace.accept(tag
                        + (success ? " 成功" : " 失败(" + failure + ")")
                        + " 搜索状态=" + searchStates
                        + " 选门=" + choosePortCount
                        + " 应用=" + applyCount
                        + " 回滚=" + undoCount
                        + " 剪枝=[" + pruned + "]");
            }
        };
    }

    public Generated generateSpatial(long seed, int roomCount, Map<String, TemplateMeta> metas,
            Map<String, StructureNbt.StructureData> templates, RandomConfig config) {
        TemplatePool pool = new TemplatePool(metas, templates);
        DebugLoggerAccess logger = traceLogger();
        var result = new SearchInput(config, pool, roomCount).search(seed, false, () -> false,
                logger == null ? null : line -> logger.logRaw("dungeon", (UUID) null, line));
        if (result.layout() == null) {
            lastLayoutFailure = result.failure();
            return null;
        }
        return describe(result.layout(), pool);
    }

    private static Generated describe(Layout layout, TemplatePool pool) {
        return new Generated(layout, TopologyFactory.fromLayout(layout), GenerationFingerprint.layout(layout),
                GenerationFingerprint.templatePool(pool.metas(), pool.templates()), GENERATOR_ID, GENERATOR_VERSION);
    }

    public Result previewAsync(Player player, String dungeonId, int count, Long seedOverride, int spacingBlocks,
            Consumer<Result> reply) {
        if (dungeonId == null || dungeonId.isBlank()) {
            return Result.fail("random.create_no_dungeon", Map.of());
        }
        RandomConfig config = configFor(dungeonId);
        if (config == null) {
            return Result.fail("random.config_invalid", Map.of("errors", configErrors.isEmpty()
                    ? dungeonId + ": " + RandomConfig.SECTION + " 段缺失"
                    : String.join("; ", configErrors)));
        }
        UUID owner = player.getUniqueId();
        PlayerDomain.State domain = domainOf(owner);
        if (domain.is(PlayerDomain.Kind.PREVIEWING) || previews.containsKey(owner)) {
            return LayoutJobs.busy();
        }
        TemplatePool pool = poolOf(dungeonId);
        if (pool.metas().isEmpty()) {
            return Result.fail("random.no_templates", Map.of());
        }
        if (requiresCorridorButMissing(config, pool.metas())) {
            return Result.fail("random.no_corridor_template", Map.of());
        }
        Location origin = player.getLocation().clone();
        int roomCount = config.roomCountFor(1);
        long baseSeed = seedOverride != null ? seedOverride : ThreadLocalRandom.current().nextLong();
        return submit(player, false, (cancelled, trace) -> {
            SearchInput input = new SearchInput(config, pool, roomCount);
            List<Layout> layouts = new ArrayList<>();
            String diagnostic = "constraint-search";
            long maxAttempts = (long) count * PREVIEW_SEED_RETRIES;
            for (long cursor = 0; layouts.size() < count && cursor < maxAttempts; cursor++) {
                var attempt = input.search(baseSeed + cursor, false, cancelled, trace);
                if (cancelled.getAsBoolean() || "budget".equals(attempt.failure())) {
                    return LayoutJobs::timeout;
                }
                if (attempt.layout() == null) {
                    diagnostic = attempt.failure();
                } else {
                    layouts.add(attempt.layout());
                }
            }
            if (layouts.size() < count) {
                Result failure = Result.fail("random.preview_layout_failed", Map.of(
                        "index", String.valueOf(layouts.size() + 1), "diagnostic", diagnostic));
                return () -> failure;
            }
            return () -> startPreview(player, domain, origin, dungeonId, input, layouts, spacingBlocks, baseSeed);
        }, reply);
    }

    private Result startPreview(Player player, PlayerDomain.State domain, Location origin, String dungeonId,
            SearchInput input, List<Layout> layouts, int spacingBlocks, long baseSeed) {
        UUID owner = player.getUniqueId();
        if (domainOf(owner) != domain || configFor(dungeonId) != input.config()
                || poolOf(dungeonId) != input.pool() || !origin.isWorldLoaded() || previews.containsKey(owner)) {
            return cancelledResult();
        }
        RandomConfig config = input.config();
        String worldName = worldNames.next("rndp");
        if (domain.hasEditor() && !domains.toPreview(owner, worldName)) {
            return cancelledResult();
        }
        Preview preview = new Preview(player, worldName, origin, domainOf(owner));
        previews.put(owner, preview);
        try {
            if (!current(preview) || domain.hasEditor() && !domains.previewingIn(owner, worldName)) {
                discardPreview(preview);
                return cancelledResult();
            }
            World world = WorldBootstrap.createWorld(worldName, config.world.type());
            List<BuildPipeline.PlannedBlock> merged = new ArrayList<>();
            int cursorX = 0;
            int entryX = Integer.MIN_VALUE;
            int entryY = Integer.MAX_VALUE;
            int entryZ = 0;
            for (Layout layout : layouts) {
                BuildPipeline.Plan plan = BuildPipeline.plan(layout, List.of(), input.pool().metas(),
                        input.pool().templates(), "stone_bricks");
                int minX = Integer.MAX_VALUE;
                int maxX = Integer.MIN_VALUE;
                for (RoomPlacement room : layout.rooms()) {
                    int footprint = Transforms
                            .footprintX(room.meta(), room.variant());
                    minX = Math.min(minX, room.originX());
                    maxX = Math.max(maxX, room.originX() + footprint);
                }
                for (var corridor : layout.corridors()) {
                    for (var cell : corridor.cells()) {
                        minX = Math.min(minX, cell.x());
                        maxX = Math.max(maxX, cell.x());
                    }
                }
                if (minX == Integer.MAX_VALUE) {
                    continue;
                }
                int shift = cursorX - minX;
                for (BuildPipeline.PlannedBlock block : plan.rooms()) {
                    merged.add(new BuildPipeline.PlannedBlock(block.x() + shift, block.y(), block.z(), block.data()));
                }
                for (BuildPipeline.PlannedBlock block : plan.connections()) {
                    merged.add(new BuildPipeline.PlannedBlock(block.x() + shift, block.y(), block.z(), block.data()));
                }
                if (entryX == Integer.MIN_VALUE) {
                    for (RoomPlacement room : layout.rooms()) {
                        if (room.nodeId() != 0) {
                            continue;
                        }
                        entryX = room.originX() + shift
                                + Transforms.footprintX(room.meta(), room.variant()) / 2;
                        entryY = room.originY();
                        entryZ = room.originZ()
                                + Transforms.footprintZ(room.meta(), room.variant()) / 2;
                        break;
                    }
                }
                cursorX += (maxX - minX) + spacingBlocks;
            }
            BuildPipeline.Plan shifted = new BuildPipeline.Plan(merged, List.of(), List.of(), merged.size());
            final int spawnX = entryX == Integer.MIN_VALUE ? 0 : entryX;
            final int spawnY = entryY == Integer.MAX_VALUE ? 64 : entryY;
            final int spawnZ = entryZ;
            TaskToken build = new BuildPipeline().start(plugin, dispatcher, world, shifted,
                    input.limits().blocksPerTick(),
                    () -> deliverPreview(preview, spawnX, spawnY, spawnZ),
                    warning -> {
                    }, exception -> {
                        failPreview(preview);
                        FailureRecorder.recordIgnoredFailure("EmakiDungeon", "random.preview.build", exception);
                    });
            preview.build = build == null ? TaskToken.UNAVAILABLE : build;
            if (preview.build.cancelled() || !current(preview)) {
                preview.build.cancel();
                discardPreview(preview);
                return cancelledResult();
            }
        } catch (RuntimeException exception) {
            discardPreview(preview);
            throw exception;
        }
        return Result.ok("random.preview_started", Map.of(
                "world", worldName,
                "count", String.valueOf(layouts.size()),
                "rooms", String.valueOf(input.roomCount()),
                "seed", String.valueOf(baseSeed)));
    }

    private boolean current(Preview preview) {
        UUID owner = preview.player.getUniqueId();
        return !jobs.closed() && previews.get(owner) == preview && Bukkit.getPlayer(owner) == preview.player
                && preview.player.isOnline() && domainOf(owner) == preview.domain;
    }

    private boolean discardPreview(Preview preview) {
        UUID owner = preview.player.getUniqueId();
        if (!previews.remove(owner, preview)) {
            return false;
        }
        preview.build.cancel();
        if (preview.domain.is(PlayerDomain.Kind.PREVIEWING) && domainOf(owner) == preview.domain) {
            domains.fromPreview(owner);
        }
        disposer.dispose(preview.worldName);
        return true;
    }

    private void failPreview(Preview preview) {
        if (discardPreview(preview)) {
            forPlayer(preview.player, () -> messages.send(preview.player, "random.preview_failed",
                    Map.of("world", preview.worldName)));
        }
    }

    private void deliverPreview(Preview preview, int x, int y, int z) {
        World world = Bukkit.getWorld(preview.worldName);
        if (!current(preview)) {
            discardPreview(preview);
            return;
        }
        if (world == null) {
            failPreview(preview);
            return;
        }
        BuildPipeline.prewarm(world, x, z, 2);
        Location target = new Location(world, x + 0.5D, y + 1.0D, z + 0.5D);
        synchronized (preview) {
            if (preview.leaving) {
                return;
            }
            if (!current(preview)) {
                discardPreview(preview);
                return;
            }
            preview.arrival = PlayerTeleports.teleport(plugin, dispatcher, preview.player, target);
        }
        preview.arrival.whenComplete((_, error) -> forPlayer(preview.player, () -> {
            if (preview.leaving || !current(preview)) {
                return;
            }
            if (error != null) {
                FailureRecorder.recordIgnoredFailure("EmakiDungeon", "random.preview.arrival", error);
            }
            if (preview.containsPlayer()) {
                messages.send(preview.player, "random.preview_entered", Map.of("world", preview.worldName));
            } else {
                failPreview(preview);
            }
        }));
    }

    public Result leavePreview(Player player) {
        return leavePreview(player, null);
    }

    public Result leavePreview(Player player, Consumer<Boolean> done) {
        UUID owner = player.getUniqueId();
        Preview preview = previews.get(owner);
        if (preview == null || preview.player != player) {
            return Result.fail("random.not_in_instance", Map.of());
        }
        CompletableFuture<Boolean> arrival;
        synchronized (preview) {
            if (preview.leaving || !current(preview)) {
                return LayoutJobs.busy();
            }
            preview.leaving = true;
            arrival = preview.arrival == null ? CompletableFuture.completedFuture(false) : preview.arrival;
        }
        if (arrival.isDone() && !preview.containsPlayer()) {
            if (!discardPreview(preview)) {
                return cancelledResult();
            }
            if (done != null) {
                forPlayer(player, () -> done.accept(true));
            }
            return Result.ok("random.preview_left", Map.of("world", preview.worldName));
        }
        Runnable retryable = () -> preview.leaving = false;
        arrival.whenComplete((_, _) -> forPlayer(player, () -> {
            if (!current(preview)) {
                return;
            }
            if (!preview.containsPlayer()) {
                finishPreviewLeave(preview, true, done);
                return;
            }
            Location back = preview.origin;
            if (!back.isWorldLoaded()) {
                World fallback = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
                back = fallback == null ? null : fallback.getSpawnLocation();
            }
            PlayerTeleports.teleport(plugin, dispatcher, player, back).whenComplete((moved, error) -> {
                if (error != null) {
                    FailureRecorder.recordIgnoredFailure("EmakiDungeon", "random.preview.leave", error);
                }
                forPlayer(player, () -> finishPreviewLeave(preview, Boolean.TRUE.equals(moved), done), retryable);
            });
        }, retryable));
        return Result.ok("random.preview_leaving", Map.of("world", preview.worldName));
    }

    private void finishPreviewLeave(Preview preview, boolean moved, Consumer<Boolean> done) {
        if (!current(preview)) {
            return;
        }
        boolean success = moved && !preview.containsPlayer();
        if (success) {
            if (!discardPreview(preview)) {
                return;
            }
        } else {
            preview.leaving = false;
        }
        if (!success || done == null) {
            messages.send(preview.player, success ? "random.preview_left" : "random.preview_leave_failed",
                    Map.of("world", preview.worldName));
        }
        if (done != null) {
            done.accept(success);
        }
    }

    private static List<Assigner.TemplateOption> templateOptions(Map<String, TemplateMeta> metas, RandomConfig config) {
        List<Assigner.TemplateOption> options = new ArrayList<>();
        for (Map.Entry<String, TemplateMeta> entry : metas.entrySet()) {
            if (TemplateModel.TYPE_CORRIDOR.equals(entry.getValue().structureType())) {
                continue;
            }
            RandomConfig.RoomType type = config.roomTypes.get(entry.getKey());
            int weight = type == null || type.weight() == null
                    ? entry.getValue().weight() : type.weight();
            int minCount = type == null ? 0 : type.minCount();
            int maxCount = type == null ? 0 : type.maxCount();
            options.add(new Assigner.TemplateOption(entry.getKey(), entry.getValue().tags(),
                    weight, minCount, maxCount, entry.getValue().anchors().size()));
        }
        options.sort((left, right) -> left.typeId().compareTo(right.typeId()));
        return options;
    }

    private static boolean requiresCorridorButMissing(RandomConfig config, Map<String, TemplateMeta> metas) {
        if (!RandomConfig.Corridor.LINK_FORCE.equals(config.corridor.linkMode())) {
            return false;
        }
        if (config.spatial.proceduralConnections()) {
            return false;
        }
        for (TemplateMeta meta : metas.values()) {
            if (TemplateModel.TYPE_CORRIDOR.equals(meta.structureType())) {
                return false;
            }
        }
        return true;
    }

    private static List<Assigner.MandatoryRule> mandatoryRules(RandomConfig config) {
        List<Assigner.MandatoryRule> rules = new ArrayList<>();
        for (RandomConfig.MandatoryRule rule : config.mandatory.values()) {
            rules.add(new Assigner.MandatoryRule(rule.tag(), rule.minCount(), rule.maxCount(),
                    rule.placementRule(), rule.percentile()));
        }
        return rules;
    }

    private void buildWorld(RandomInstance instance, Bake.Result baked, SearchInput input, PlayerDomain.State domain) {
        World world = WorldBootstrap.createWorld(instance.instanceId(), input.config().world.type());
        File flowFile = WorldFolders.dataDir(worldContainer, instance.instanceId())
                .resolve("flow.yml").toFile();
        try {
            Files.createDirectories(flowFile.getParentFile().toPath());
            YamlFiles.save(flowFile, baked.flowRoot());
        } catch (IOException exception) {
            failInstance(instance, "flow_write_failed");
            return;
        }
        BuildPipeline.Plan plan = BuildPipeline.plan(instance.layout(),
                List.of(), input.pool().metas(), input.pool().templates(), "stone_bricks");
        TaskToken build = new BuildPipeline().start(plugin, dispatcher, world, plan,
                input.limits().blocksPerTick(), () -> {
                    builds.remove(instance);
                    finishBuild(instance, world, plan, input, domain);
                }, warning -> instance.record("warn " + warning), exception -> {
                    FailureRecorder.recordIgnoredFailure("EmakiDungeon", "random.instance.build", exception);
                    failInstance(instance, "build_failed");
                });
        if (build == null || build.cancelled()) {
            failInstance(instance, "build_unavailable");
        } else if (instance.state() == RandomInstanceState.GENERATING && !jobs.closed()) {
            builds.put(instance, build);
        } else {
            build.cancel();
        }
    }

    private void finishBuild(RandomInstance instance, World world, BuildPipeline.Plan plan,
            SearchInput input, PlayerDomain.State domain) {
        if (jobs.closed() || instance.state() != RandomInstanceState.GENERATING
                || instances.get(instance.instanceId()) != instance) {
            return;
        }
        BuildValidator.Report report = new BuildValidator(input.pool().metas())
                .validate(world, instance.layout(), plan);
        if (!report.passed()) {
            instance.record("validate_failed " + report.failures());
            failInstance(instance, "build_validation_failed");
            return;
        }
        int[] spawn = spawnOf(instance);
        BuildPipeline.prewarm(world, spawn[0], spawn[2], input.config().world.prewarmRadiusChunks());
        spawnCapturedEntities(world, instance);
        DungeonInstance dungeonInstance = new DungeonInstance(instance.instanceId(), "random",
                new WorldCommandQueue(total -> messages.warning(null, "console.world_command_deferred",
                        Map.of("world", instance.instanceId(), "count", String.valueOf(total)))));
        if (!registry.register(dungeonInstance)) {
            failInstance(instance, "register_failed");
            return;
        }
        instance.dungeonInstance(dungeonInstance);
        if (!dungeonInstance.transition(InstanceState.CREATING, InstanceState.MOUNTING)
                || !dungeonInstance.transition(InstanceState.MOUNTING, InstanceState.IDLE)) {
            failInstance(instance, "state_failed");
            return;
        }
        var runtime = flowFactory.apply(dungeonInstance);
        if (runtime != null) {
            dungeonInstance.setFlowRuntime(runtime);
        }
        if (registerHook != null) {
            registerHook.accept(dungeonInstance);
        }
        if (dungeonInstance.flowRuntime() != null) {
            var flowRuntime = dungeonInstance.flowRuntime();
            dungeonInstance.startLoop(plugin, dispatcher, event -> {
                flowRuntime.onEvent(event);
                var scriptSession = dungeonInstance.scriptSession();
                if (scriptSession != null) {
                    scriptSession.onIngress(event);
                }
            }, () -> {
            }, throwable -> failInstance(instance, "runtime_crash"));
        }
        if (!instance.transition(RandomInstanceState.GENERATING, RandomInstanceState.READY)) {
            dungeonInstance.closeLoop();
            registry.unregister(instance.instanceId());
            return;
        }
        instance.record("ready");
        instanceStore.save(instance);
        UUID waiting = instance.testPlayer();
        Player online = waiting == null ? null : Bukkit.getPlayer(waiting);
        if (online != null && domainOf(waiting) == domain) {
            forPlayer(online, () -> {
                if (domainOf(waiting) == domain && instances.get(instance.instanceId()) == instance) {
                    enter(online, instance.instanceId());
                }
            });
        }
    }

    private int[] spawnOf(RandomInstance instance) {
        var flowFile = WorldFolders.dataDir(worldContainer, instance.instanceId())
                .resolve("flow.yml").toFile();
        YamlSection root = YamlFiles.load(flowFile);
        YamlSection spawn = root == null ? null : root.getSection("spawn_point");
        YamlSection location = spawn == null ? null : spawn.getSection("location");
        if (location == null) {
            return new int[] {0, 64, 0};
        }
        return new int[] {
                location.getDouble("x", 0.0D).intValue(),
                location.getDouble("y", 64.0D).intValue(),
                location.getDouble("z", 0.0D).intValue()};
    }

    private void spawnCapturedEntities(World world, RandomInstance instance) {
        for (RoomPlacement room : instance.layout().rooms()) {
            for (Map<String, Object> entry : room.meta().entities()) {
                try {
                    org.bukkit.entity.EntityType type = org.bukkit.entity.EntityType.valueOf(
                            String.valueOf(entry.get("type")));
                    double lx = entry.get("x") instanceof Number number ? number.doubleValue() : 0.0D;
                    double ly = entry.get("y") instanceof Number number ? number.doubleValue() : 0.0D;
                    double lz = entry.get("z") instanceof Number number ? number.doubleValue() : 0.0D;
                    double[] local = Transforms.transformExact(
                            room.meta(), room.variant(), lx, ly, lz);
                    float yaw = (float) (entry.get("yaw") instanceof Number number ? number.doubleValue() : 0.0D)
                            + room.variant().rotations();
                    Location location = new Location(world, room.originX() + local[0],
                            room.originY() + local[1], room.originZ() + local[2], yaw, 0.0F);
                    var entity = world.spawnEntity(location, type);
                    if (entry.get("name") != null) {
                        entity.customName(net.kyori.adventure.text.Component.text(
                                String.valueOf(entry.get("name"))));
                    }
                } catch (RuntimeException ignored) {
                }
            }
        }
    }

    private void cancelBuild(RandomInstance instance) {
        TaskToken build = builds.remove(instance);
        if (build != null) {
            build.cancel();
        }
    }

    private void failInstance(RandomInstance instance, String reason) {
        cancelBuild(instance);
        if (instance.state() == RandomInstanceState.DESTROYED || instances.get(instance.instanceId()) != instance) {
            return;
        }
        instance.record("failed " + reason);
        instance.forceState(RandomInstanceState.FAILED);
        instanceStore.save(instance);
        DungeonInstance dungeonInstance = instance.dungeonInstance();
        if (dungeonInstance != null) {
            dungeonInstance.closeLoop();
            registry.unregister(instance.instanceId());
        }
        mapService.remove(instance.instanceId());
        disposer.dispose(instance.instanceId());
        instance.forceState(RandomInstanceState.DESTROYED);
        instanceStore.save(instance);
    }

    public Result enter(Player player, String instanceId) {
        RandomInstance instance = instances.get(instanceId);
        if (instance == null) {
            return Result.fail("random.unknown_instance", Map.of("instance", String.valueOf(instanceId)));
        }
        if (instance.state() != RandomInstanceState.READY && instance.state() != RandomInstanceState.RUNNING) {
            return Result.fail("random.instance_not_ready", Map.of("instance", instanceId,
                    "state", instance.state().name()));
        }
        World world = Bukkit.getWorld(instanceId);
        if (world == null) {
            return Result.fail("random.world_missing", Map.of("instance", instanceId));
        }
        int[] spawn = spawnOf(instance);
        Location entry = new Location(world, spawn[0] + 0.5D, spawn[1], spawn[2] + 0.5D);
        instance.transition(RandomInstanceState.READY, RandomInstanceState.RUNNING);
        DungeonInstance dungeonInstance = instance.dungeonInstance();
        if (dungeonInstance != null) {
            dungeonInstance.transition(InstanceState.IDLE, InstanceState.RUNNING);
        }
        PlayerTeleports.teleport(plugin, dispatcher, player, entry).whenComplete((moved, error) -> {
            if (Boolean.TRUE.equals(moved)) {
                dispatcher.runForEntity(plugin, player, () -> giveMap(player, instance), () -> {
                });
            }
        });
        instance.record("enter " + player.getUniqueId());
        instanceStore.save(instance);
        return Result.ok("random.entered", Map.of("instance", instanceId));
    }

    private void giveMap(Player player, RandomInstance instance) {
        RandomConfig config = configFor(instance.dungeonId());
        if (config == null || !config.treasureMap.enabled() || instance.layout() == null) {
            return;
        }
        List<TreasureMapService.RoomCell> cells = new ArrayList<>();
        List<RoomPlacement> placed = instance.layout().rooms();
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (RoomPlacement room : placed) {
            int x = room.originX() + Transforms
                    .footprintX(room.meta(), room.variant()) / 2;
            int z = room.originZ() + Transforms.footprintZ(room.meta(), room.variant()) / 2;
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minZ = Math.min(minZ, z);
            maxZ = Math.max(maxZ, z);
        }
        double scale = Math.min(1.0D, Math.min(60.0D / Math.max(1, maxX - minX),
                60.0D / Math.max(1, maxZ - minZ)));
        int floors = 1;
        for (RoomPlacement room : placed) {
            int floor = instance.layout().floorOf(room.nodeId());
            floors = Math.max(floors, floor);
            String icon = null;
            for (String tag : room.meta().tags()) {
                String mapped = config.treasureMap.targetIcons().get(tag);
                if (mapped != null) {
                    icon = mapped;
                    break;
                }
            }
            int centerX = room.originX() + Transforms
                    .footprintX(room.meta(), room.variant()) / 2;
            int centerZ = room.originZ() + Transforms.footprintZ(room.meta(), room.variant()) / 2;
            cells.add(new TreasureMapService.RoomCell(room.nodeId(),
                    Math.max(0, Math.min(63, 2 + (int) Math.round((centerX - minX) * scale))),
                    Math.max(0, Math.min(63, 2 + (int) Math.round((centerZ - minZ) * scale))),
                    floor, icon));
        }
        List<int[]> links = new ArrayList<>();
        for (Placement.LinkRecord link : instance.layout().links()) {
            links.add(new int[] {link.parentNodeId(), link.childNodeId()});
        }
        TreasureMapService.InstanceMap map = mapService.create(instance.instanceId(), cells, links,
                config.treasureMap.showUnexploredOutline(), config.treasureMap.floorMarkers(), floors);
        MapView view = Bukkit.createMap(Bukkit.getWorld(instance.instanceId()));
        mapService.bind(instance.instanceId(), player, view, null);
        ItemStack item = map.createItem(null);
        MapMeta meta = (MapMeta) item.getItemMeta();
        if (meta != null && view != null) {
            meta.setMapView(view);
            item.setItemMeta(meta);
        }
        player.getInventory().addItem(item);
    }

    public Result leave(Player player) {
        if (previews.containsKey(player.getUniqueId())) {
            return leavePreview(player);
        }
        String instanceId = null;
        RandomInstance found = null;
        for (RandomInstance instance : instances.values()) {
            if (instance.state() == RandomInstanceState.RUNNING
                    && player.getWorld() != null
                    && player.getWorld().getName().equals(instance.instanceId())) {
                instanceId = instance.instanceId();
                found = instance;
                break;
            }
        }
        if (instanceId == null) {
            return Result.fail("random.not_in_instance", Map.of());
        }
        if (found != null && found.dungeonInstance() != null
                && found.dungeonInstance().flowRuntime() != null) {
            found.dungeonInstance().flowRuntime().clearHintBossBar(player.getUniqueId());
        }
        PlayerTeleports.teleport(plugin, dispatcher, player, Bukkit.getWorlds().get(0).getSpawnLocation());
        mapService.explore(instanceId, -1);
        return Result.ok("random.left", Map.of("instance", instanceId));
    }

    public void stopFor(Player player, String instanceId, Consumer<Result> reply) {
        if (dispatcher.ownsGlobal()) {
            reply.accept(stop(instanceId));
            return;
        }
        RandomInstance instance = instances.get(instanceId);
        if (instance == null) {
            reply.accept(Result.fail("random.unknown_instance", Map.of("instance", instanceId)));
            return;
        }
        dispatcher.submitGlobal(plugin, () -> jobs.closed() || instances.get(instanceId) != instance
                ? cancelledResult() : stop(instanceId)).whenComplete((result, failure) -> {
            Result response = failure == null ? result : LayoutJobs.failed(failure);
            forPlayer(player, () -> reply.accept(response));
        });
    }

    public Result stop(String instanceId) {
        RandomInstance instance = instances.get(instanceId);
        if (instance == null) {
            return Result.fail("random.unknown_instance", Map.of("instance", String.valueOf(instanceId)));
        }
        cancelBuild(instance);
        instance.forceState(RandomInstanceState.REWARDING);
        instance.forceState(RandomInstanceState.RESETTING);
        World world = Bukkit.getWorld(instanceId);
        List<CompletableFuture<Boolean>> restorations = new ArrayList<>();
        if (world != null && !Bukkit.getWorlds().isEmpty()) {
            Location mainSpawn = Bukkit.getWorlds().get(0).getSpawnLocation();
            for (Player player : List.copyOf(Bukkit.getOnlinePlayers())) {
                if (world.equals(player.getWorld())) {
                    restorations.add(PlayerTeleports.teleport(plugin, dispatcher, player, mainSpawn));
                }
            }
        }
        DungeonInstance dungeonInstance = instance.dungeonInstance();
        if (dungeonInstance != null) {
            dungeonInstance.closeLoop();
            registry.unregister(instanceId);
        }
        mapService.remove(instanceId);
        roomBoundsByInstance.remove(instanceId);
        instance.forceState(RandomInstanceState.DESTROYED);
        instance.record("destroyed");
        instanceStore.save(instance);
        CompletableFuture.allOf(restorations.toArray(new CompletableFuture[0]))
                .exceptionally(error -> null)
                .whenComplete((ignored, error) -> disposer.dispose(instanceId));
        return Result.ok("random.stopped", Map.of("instance", instanceId));
    }

    public Result replayAsync(Player player, String recordName, Consumer<Result> reply) {
        return submit(player, false, (cancelled, trace) -> replay(recordName, cancelled, trace), reply);
    }

    private Supplier<Result> replay(String recordName, BooleanSupplier cancelled, Consumer<String> trace) {
        RandomInstance record = instanceStore.load(recordName);
        if (record == null) {
            return () -> Result.fail("random.record_missing", Map.of("record", String.valueOf(recordName)));
        }
        RandomConfig config = configFor(record.dungeonId());
        if (config == null) {
            return () -> Result.fail("random.replay_config_missing", Map.of("record", recordName,
                    "dungeon", String.valueOf(record.dungeonId())));
        }
        if (!GENERATOR_ID.equals(record.generatorId())
                || record.algorithmVersion() != GENERATOR_VERSION || record.layoutHash().isBlank()
                || record.templatePoolHash().isBlank()) {
            return () -> Result.fail("random.replay_unsupported", Map.of("record", recordName));
        }
        if (!record.configHash().equals(config.configHash)) {
            return () -> Result.fail("random.replay_config_mismatch", Map.of(
                    "record", recordName,
                    "expected", record.configHash(),
                    "actual", config.configHash));
        }
        TemplatePool pool = poolOf(record.dungeonId());
        SearchInput input = new SearchInput(config, pool, record.roomCount());
        Result result = compareReplay(recordName, record, input, cancelled, trace);
        return () -> configFor(record.dungeonId()) == config && poolOf(record.dungeonId()) == pool
                ? result : cancelledResult();
    }

    private Result compareReplay(String recordName, RandomInstance record, SearchInput input,
            BooleanSupplier cancelled, Consumer<String> trace) {
        TemplatePool pool = input.pool();
        String actual = "unavailable";
        for (int mode = 0; mode < 2; mode++) {
            var attempt = input.search(record.seed(), mode == 1, cancelled, trace);
            if (cancelled.getAsBoolean() || "budget".equals(attempt.failure())) {
                return LayoutJobs.timeout();
            }
            if (attempt.layout() == null) {
                continue;
            }
            String hash = GenerationFingerprint.layout(attempt.layout());
            if (mode == 0) {
                actual = hash;
            }
            if (!hash.equals(record.layoutHash())) {
                continue;
            }
            if (!GenerationFingerprint.templatePool(pool.metas(), pool.templates()).equals(record.templatePoolHash())) {
                break;
            }
            return Result.ok("random.replay_ok", Map.of("record", recordName,
                    "topology-hash", TopologyFactory.fromLayout(attempt.layout()).hash()));
        }
        return Result.fail("random.replay_layout_mismatch", Map.of(
                "record", recordName, "expected", record.layoutHash(), "actual", actual));
    }

    public List<String> records() {
        return instanceStore.listRecords();
    }

    private void sweep() {
        for (RandomInstance instance : instances.values()) {
            if (instance.state() != RandomInstanceState.RUNNING || instance.layout() == null) {
                continue;
            }
            Layout layout = instance.layout();
            List<RoomBounds> rooms = roomBoundsFor(instance, layout);
            World world = Bukkit.getWorld(instance.instanceId());
            if (world == null) {
                continue;
            }
            for (Player player : world.getPlayers()) {
                Location location = player.getLocation();
                double x = location.getX();
                double y = location.getY();
                double z = location.getZ();
                for (RoomBounds room : rooms) {
                    if (x < room.minX() || y < room.minY() || z < room.minZ()
                            || x > room.maxX() || y > room.maxY() || z > room.maxZ()) {
                        continue;
                    }
                    mapService.explore(instance.instanceId(), room.nodeId());
                }
            }
        }
    }

    private List<RoomBounds> roomBoundsFor(RandomInstance instance, Layout layout) {
        CachedRoomBounds cached = roomBoundsByInstance.get(instance.instanceId());
        if (cached != null && cached.layout() == layout) {
            return cached.rooms();
        }
        List<RoomBounds> computed = new ArrayList<>(layout.rooms().size());
        for (RoomPlacement room : layout.rooms()) {
            computed.add(new RoomBounds(
                    room.nodeId(),
                    room.originX(),
                    room.originY(),
                    room.originZ(),
                    room.originX() + Transforms.footprintX(room.meta(), room.variant()),
                    room.originY() + room.meta().sizeY(),
                    room.originZ() + Transforms.footprintZ(room.meta(), room.variant())));
        }
        List<RoomBounds> immutable = List.copyOf(computed);
        roomBoundsByInstance.put(instance.instanceId(), new CachedRoomBounds(layout, immutable));
        return immutable;
    }
}
