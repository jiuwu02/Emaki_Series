package emaki.jiuwu.craft.dungeon;
import emaki.jiuwu.craft.corelib.api.condition.ConditionEvaluator;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.CoreLibHost;
import emaki.jiuwu.craft.corelib.api.condition.CoreCondition;
import emaki.jiuwu.craft.dungeon.flow.DungeonConditions;
import emaki.jiuwu.craft.corelib.api.condition.CoreConditionRegistration;
import emaki.jiuwu.craft.corelib.api.contract.ApiStatus;
import emaki.jiuwu.craft.corelib.api.data.PlayerDataLease;
import emaki.jiuwu.craft.corelib.api.data.PlayerDomainRepository;
import emaki.jiuwu.craft.corelib.api.data.SharedStateRepository;
import emaki.jiuwu.craft.corelib.api.text.ConsoleOutputs;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.chat.ChatInputService;
import emaki.jiuwu.craft.corelib.api.debug.DebugCommand;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.gui.GuiService;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.metrics.MetricsRegistration;
import emaki.jiuwu.craft.corelib.api.plugin.AbstractConfigurableEmakiPlugin;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccessProvider;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.dungeon.action.ActionBridge;
import emaki.jiuwu.craft.dungeon.api.EmakiDungeonApi;
import emaki.jiuwu.craft.dungeon.apiimpl.ServiceBackedDungeonBridge;
import emaki.jiuwu.craft.dungeon.audit.AuditService;
import emaki.jiuwu.craft.dungeon.bridge.DungeonBetterHudBridge;
import emaki.jiuwu.craft.dungeon.challenge.ChallengeGuiService;
import emaki.jiuwu.craft.dungeon.challenge.ChallengeService;
import emaki.jiuwu.craft.dungeon.command.DungeonCommandAdapter;
import emaki.jiuwu.craft.dungeon.command.DungeonCommandRouter;
import emaki.jiuwu.craft.dungeon.command.PartyCommandSupport;
import emaki.jiuwu.craft.dungeon.config.AppConfig;
import emaki.jiuwu.craft.dungeon.config.DungeonConfig;
import emaki.jiuwu.craft.dungeon.drop.DropRouter;
import emaki.jiuwu.craft.dungeon.drop.RewardChestService;
import emaki.jiuwu.craft.dungeon.editor.EditorGui;
import emaki.jiuwu.craft.dungeon.editor.EditorService;
import emaki.jiuwu.craft.dungeon.editor.EditorSession;
import emaki.jiuwu.craft.dungeon.editor.EditorStateStore;
import emaki.jiuwu.craft.dungeon.flow.FlowDefinition;
import emaki.jiuwu.craft.dungeon.flow.FlowLoader;
import emaki.jiuwu.craft.dungeon.flow.FlowRuntime;
import emaki.jiuwu.craft.dungeon.flow.RegionTracker;
import emaki.jiuwu.craft.dungeon.guard.BoundaryGuard;
import emaki.jiuwu.craft.dungeon.guard.CommandGuard;
import emaki.jiuwu.craft.dungeon.guard.TeleportGuard;
import emaki.jiuwu.craft.dungeon.hud.InstanceHudService;
import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;
import emaki.jiuwu.craft.dungeon.isolation.MessageIsolation;
import emaki.jiuwu.craft.dungeon.leaderboard.LeaderboardStore;
import emaki.jiuwu.craft.dungeon.limit.LimitService;
import emaki.jiuwu.craft.dungeon.match.MatchmakingService;
import emaki.jiuwu.craft.dungeon.listener.DungeonChatListener;
import emaki.jiuwu.craft.dungeon.listener.DungeonLifecycleListener;
import emaki.jiuwu.craft.dungeon.listener.FlowEventListeners;
import emaki.jiuwu.craft.dungeon.listener.FlowMobListener;
import emaki.jiuwu.craft.dungeon.listener.FlowModuleListener;
import emaki.jiuwu.craft.dungeon.listener.FlowPlayerListener;
import emaki.jiuwu.craft.dungeon.listener.MobDeathListener;
import emaki.jiuwu.craft.dungeon.listener.PlayerStateListener;
import emaki.jiuwu.craft.dungeon.monitor.PerformanceMonitor;
import emaki.jiuwu.craft.dungeon.orchestration.DestroyArbiter;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceCoordinator;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceRegistry;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceSlotAllocator;
import emaki.jiuwu.craft.dungeon.party.PartiesStore;
import emaki.jiuwu.craft.dungeon.party.PartyService;
import emaki.jiuwu.craft.dungeon.placeholder.DungeonPlaceholderExpansion;
import emaki.jiuwu.craft.dungeon.placeholder.DungeonRecordStore;
import emaki.jiuwu.craft.dungeon.recovery.RecoveryService;
import emaki.jiuwu.craft.dungeon.rewardbox.RewardBoxGui;
import emaki.jiuwu.craft.dungeon.rewardbox.RewardBoxService;
import emaki.jiuwu.craft.dungeon.score.ScoreTracker;
import emaki.jiuwu.craft.dungeon.script.ScriptRuntimeManager;
import emaki.jiuwu.craft.dungeon.settlement.SettlementService;
import emaki.jiuwu.craft.dungeon.snapshot.PlayersDataStore;
import emaki.jiuwu.craft.dungeon.snapshot.SnapshotManager;
import emaki.jiuwu.craft.dungeon.snapshot.SnapshotsStore;
import emaki.jiuwu.craft.dungeon.state.DungeonDeathContextProvider;
import emaki.jiuwu.craft.dungeon.state.PlayerStateService;
import emaki.jiuwu.craft.dungeon.storage.InstancesStore;
import emaki.jiuwu.craft.dungeon.chat.ChatBackend;
import emaki.jiuwu.craft.dungeon.chat.ChatBackendRegistry;
import emaki.jiuwu.craft.dungeon.chat.DungeonChatSessionSync;
import emaki.jiuwu.craft.dungeon.team.TeamAccess;
import emaki.jiuwu.craft.dungeon.team.TeamBackendRegistry;
import emaki.jiuwu.craft.dungeon.team.TeamLifecycleHook;
import emaki.jiuwu.craft.dungeon.team.TeamLifecycleRegistry;
import emaki.jiuwu.craft.dungeon.tempitem.TempItemManager;
import emaki.jiuwu.craft.dungeon.ticket.TicketService;
import emaki.jiuwu.craft.dungeon.trigger.TriggerType;
import emaki.jiuwu.craft.dungeon.type.DungeonType;
import emaki.jiuwu.craft.dungeon.type.DungeonTypeRegistry;
import emaki.jiuwu.craft.dungeon.world.TemplateRepository;
import emaki.jiuwu.craft.dungeon.world.WorldCloner;
import emaki.jiuwu.craft.dungeon.world.WorldDisposer;
import emaki.jiuwu.craft.dungeon.world.WorldFolders;
import emaki.jiuwu.craft.dungeon.world.WorldMounts;
import emaki.jiuwu.craft.dungeon.world.WorldNames;
import emaki.jiuwu.craft.dungeon.world.WorldPool;
import emaki.jiuwu.craft.dungeon.world.WorldPrewarmGate;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.trigger.CoreDeathContextRegistration;
import java.io.IOException;
import java.util.Collection;
import java.util.UUID;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.PluginManager;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.dungeon.log.DungeonLogTag;

public class EmakiDungeonPlugin extends AbstractConfigurableEmakiPlugin<AppConfig> implements MessageAccessProvider {

    private static final String MODULE = "dungeon";
    private static final String ROOT_COMMAND = "edungeon";
    private static final long SHUTDOWN_DRAIN_SECONDS = 5L;
    private static final Set<String> DEBUG_MODULES = Set.of(MODULE);
    private static final String API_VERSION = "1.0.0";
    private static final int BSTATS_PLUGIN_ID = 35153;
    private static final String STARTUP_ASCII = """
 ______  __    __  ______  __  __   __  _____   __  __  __   __  ______  ______  ______  __   __
/\\  ___\\/\\ "-./  \\/\\  __ \\/\\ \\/ /  /\\ \\/\\  __-./\\ \\/\\ \\/\\ "-.\\ \\/\\  ___\\/\\  ___\\/\\  __ \\/\\ "-.\\ \\
\\ \\  __\\\\ \\ \\-./\\ \\ \\  __ \\ \\  _"-.\\ \\ \\ \\ \\/\\ \\ \\ \\_\\ \\ \\ \\-.  \\ \\ \\__ \\ \\  __\\\\ \\ \\/\\ \\ \\ \\-.  \\
 \\ \\_____\\ \\_\\ \\ \\_\\ \\_\\ \\_\\ \\_\\ \\_\\\\ \\_\\ \\____-\\ \\_____\\ \\_\\\\"\\_\\ \\_____\\ \\_____\\ \\_____\\ \\_\\\\"\\_\\
  \\/_____/\\/_/  \\/_/\\/_/\\/_/\\/_/\\/_/ \\/_/\\/____/ \\/_____/\\/_/ \\/_/\\/_____/\\/_____/\\/_____/\\/_/ \\/_/
""";
    private static final int STARTUP_ASCII_START_COLOR = 0x1E3A8A;
    private static final int STARTUP_ASCII_END_COLOR = 0x8B5CF6;
    private static final String DEFAULT_PREFIX = "<gray>[ <gradient:#1E3A8A:#8B5CF6>EmakiDungeon</gradient> ]</gray>";
    static final String FOLIA_MARKER = "io.papermc.paper.threadedregions.RegionizedServer";

    private final AtomicBoolean shutdownStarted = new AtomicBoolean(false);

    private final List<CoreConditionRegistration> conditionRegistrations = new CopyOnWriteArrayList<>();

    YamlConfigLoader<AppConfig> appConfigLoader;
    MessageAccess messageService;
    LanguageAccess languageLoader;
    private ServiceBackedDungeonBridge bridge;
    DebugCommand debugCommand;
    InstanceCoordinator coordinator;
    ChallengeService challenge;
    PartyService parties;
    RecoveryService recovery;
    private emaki.jiuwu.craft.dungeon.exit.InstanceExitService exitService;
    private SnapshotManager snapshots;
    private CommandGuard commandGuard;
    private BoundaryGuard boundaryGuard;
    private TeleportGuard teleportGuard;
    private ChatInputService chatInputService;
    private GuiService guiService;
    private emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader guiTemplates;
    private DungeonCommandRouter router;
    private RegionTracker regionTracker;
    private PlayerStateService stateService;
    private FlowModuleListener flowModuleListener;
    private ActionBridge actionBridge;
    private ScoreTracker scoreTracker;
    private LeaderboardStore leaderboard;
    private SettlementService settlement;
    private RewardBoxService rewardBox;
    private RewardBoxGui rewardBoxGui;
    private RewardChestService rewardChests;
    private EditorService editorService;
    private ScriptRuntimeManager scriptManager;
    private AuditService auditService;
    private PerformanceMonitor performanceMonitor;
    private InstanceRegistry registry;
    private CoreDeathContextRegistration deathContextRegistration;
    private emaki.jiuwu.craft.dungeon.random.RandomDungeonService randomService;
    private Function<String, DungeonConfig> configOf;
    private DungeonTypeRegistry typeRegistry;
    private DungeonRecordStore records;
    private DungeonPlaceholderExpansion placeholderExpansion;
    private InstanceHudService hud;
    private MatchmakingService matchmaking;
    private DungeonBetterHudBridge betterHudBridge;
    private MetricsRegistration metrics;
    boolean runtimeInitialized;
    private final Set<String> registeredDungeonPermissions =
            ConcurrentHashMap.newKeySet();

    public EmakiDungeonPlugin() {
        super(AppConfig::defaults);
    }

    @Override
    public void onEnable() {
        ConsoleOutputs.sendGradientAscii(this, STARTUP_ASCII,
                STARTUP_ASCII_START_COLOR, STARTUP_ASCII_END_COLOR);
        LogTags.registerTags(this, DungeonLogTag.values());
        shutdownStarted.set(false);
        languageLoader = EmakiCoreLibApi.createModuleLanguageAccess(this);
        languageLoader.load();
        messageService = EmakiCoreLibApi.createModuleMessageAccess(this, DEFAULT_PREFIX,
                languageLoader::getMessage,
                (key, replacements) -> {
                    String template = languageLoader.getMessage(key);
                    Map<String, ?> safe = replacements == null ? Map.of() : replacements;
                    String converted = template;
                    for (Map.Entry<String, ?> entry : safe.entrySet()) {
                        if (entry.getKey() == null || entry.getKey().isBlank()) {
                            continue;
                        }
                        converted = converted.replace("<" + entry.getKey() + ">",
                                "%" + entry.getKey() + "%");
                    }
                    return Texts.formatTemplate(converted, safe);
                },
                true);
        appConfigLoader = new YamlConfigLoader<>(this, "config.yml", "config.yml",
                AppConfig::defaults, AppConfig::parse, "console.loader_config_load_error", "version");
        appConfigLoader.load();
        setDebugLogger(EmakiCoreLibApi.createModuleDebugLogger(this, languageLoader));
        debugLogger().setFallbackLoader(EmakiCoreLibApi.getService(LanguageAccess.class));
        debugCommand = new DebugCommand(debugLogger(), DEBUG_MODULES, getName());
        ensureDataDirectories();
        bootstrapInstanceRuntime();
        registerCommandHandler();
        installPublicApi();
        registerDungeonConditions();
        ensureBetterHudBridge();
        metrics = EmakiCoreLibApi.registerMetrics(this, BSTATS_PLUGIN_ID);
        runtimeInitialized = true;
        messageService.info(LogTag.STARTUP, "console.plugin_starting");
        messageService.info(LogTag.STARTUP, "console.plugin_started");
    }

    private void registerDungeonConditions() {
        for (CoreCondition condition : DungeonConditions.all()) {
            CoreConditionRegistration registration = EmakiCoreLibApi.registerCondition(this, condition);
            if (registration.successful()) {
                conditionRegistrations.add(registration);
            } else {
                messageService.warning(null,
                        "console.condition_registration_failed",
                        Map.of("id", condition.id(), "reason", registration.reasonKey()));
            }
        }
    }

    private void revokeDungeonConditions() {
        for (CoreConditionRegistration registration : conditionRegistrations) {
            registration.close();
        }
        conditionRegistrations.clear();
    }

    @Override
    public void onDisable() {
        if (!shutdownStarted.compareAndSet(false, true)) {
            return;
        }
        revokeDungeonConditions();
        if (deathContextRegistration != null) {
            deathContextRegistration.close();
            deathContextRegistration = null;
        }
        AtomicInteger shutdownFailures = new AtomicInteger();
        CompletableFuture<Boolean> rewardBoxDrain = rewardBox == null
                ? CompletableFuture.completedFuture(Boolean.TRUE)
                : rewardBox.drainWrites();
        if (metrics != null) {
            metrics.close();
            metrics = null;
        }
        if (betterHudBridge != null) {
            betterHudBridge.shutdown();
            betterHudBridge = null;
        }
        if (matchmaking != null) {
            matchmaking.shutdown();
            matchmaking = null;
        }
        if (challenge != null) {
            challenge.shutdown();
            challenge = null;
        }
        if (hud != null) {
            hud.shutdown();
            hud = null;
        }
        if (randomService != null) {
            randomService.shutdown();
            randomService = null;
        }
        if (regionTracker != null) {
            regionTracker.shutdown();
            regionTracker = null;
        }
        if (stateService != null) {
            stateService.shutdown();
            stateService = null;
        }
        if (flowModuleListener != null) {
            flowModuleListener.shutdown();
            flowModuleListener = null;
        }
        if (actionBridge != null) {
            actionBridge.closeAll();
            actionBridge = null;
        }
        if (boundaryGuard != null) {
            boundaryGuard.shutdown();
            boundaryGuard = null;
        }
        if (editorService != null) {
            editorService.closeAll();
            editorService = null;
        }
        if (chatInputService != null) {
            chatInputService.close();
            chatInputService = null;
        }
        if (guiService != null) {
            guiService.closeAll();
            guiService = null;
        }
        if (parties != null) {
            if (!parties.shutdown()) {
                shutdownFailures.incrementAndGet();
            }
            parties = null;
        }
        if (commandGuard != null) {
            commandGuard.restoreCommandMap();
            commandGuard = null;
        }
        if (coordinator != null) {
            if (!coordinator.shutdown()) {
                shutdownFailures.incrementAndGet();
            }
            coordinator = null;
        }
        if (performanceMonitor != null) {
            performanceMonitor.close();
            performanceMonitor = null;
        }
        if (auditService != null) {
            auditService.close();
            auditService = null;
        }
        if (scriptManager != null) {
            scriptManager.close();
            scriptManager = null;
        }
        if (teleportGuard != null) {
            teleportGuard = null;
        }
        if (!awaitRewardBoxDrain(rewardBoxDrain)) {
            shutdownFailures.incrementAndGet();
        }
        rewardBox = null;
        rewardBoxGui = null;
        if (shutdownFailures.get() > 0) {
            messageService.warning(LogTag.SHUTDOWN, "console.shutdown_incomplete", Map.of(
                    "count", String.valueOf(shutdownFailures.get())));
        }
        recovery = null;
        snapshots = null;
        router = null;
        typeRegistry = null;
        if (placeholderExpansion != null) {
            placeholderExpansion.unregister();
            placeholderExpansion = null;
        }
        records = null;
        if (bridge != null) {
            EmakiDungeonApi.uninstall(bridge);
            bridge = null;
        }
        debugCommand = null;
        runtimeInitialized = false;
        if (messageService != null) {
            messageService.info(LogTag.SHUTDOWN, "console.plugin_stopped");
        }
    }

    private boolean awaitRewardBoxDrain(CompletableFuture<Boolean> drain) {
        if (drain == null) {
            return true;
        }
        try {
            return Boolean.TRUE.equals(drain.get(SHUTDOWN_DRAIN_SECONDS, TimeUnit.SECONDS));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            messageService.warning(LogTag.SHUTDOWN, "console.rewardbox_drain_interrupted");
            return false;
        } catch (ExecutionException | CancellationException failure) {
            LogTags.send(getLogger(), LogTag.SHUTDOWN, Level.WARNING, "console.rewardbox_drain_failed",
                    Map.of("error", describeShutdownFailure(failure)), failure);
            return false;
        } catch (TimeoutException timeout) {
            LogTags.send(getLogger(), LogTag.SHUTDOWN, Level.WARNING, "console.rewardbox_drain_timeout",
                    Map.of("seconds", String.valueOf(SHUTDOWN_DRAIN_SECONDS)), timeout);
            return false;
        }
    }

    private String describeShutdownFailure(Throwable failure) { return new EmakiDungeonPluginDelegate(this).describeShutdownFailure(failure); }

    @Override
    public YamlConfigLoader<AppConfig> appConfigLoader() { return new EmakiDungeonPluginDelegate(this).appConfigLoader(); }

    public MessageAccess messageService() { return new EmakiDungeonPluginDelegate(this).messageService(); }

    public LanguageAccess languageLoader() { return new EmakiDungeonPluginDelegate(this).languageLoader(); }

    public DebugCommand debugCommand() { return new EmakiDungeonPluginDelegate(this).debugCommand(); }

    public InstanceCoordinator instanceCoordinator() { return new EmakiDungeonPluginDelegate(this).instanceCoordinator(); }

    public ChallengeService challengeService() { return new EmakiDungeonPluginDelegate(this).challengeService(); }

    public RecoveryService recoveryService() { return new EmakiDungeonPluginDelegate(this).recoveryService(); }

    public boolean runtimeInitialized() { return new EmakiDungeonPluginDelegate(this).runtimeInitialized(); }

    private void registerCommandHandler() {
        registerCommand(ROOT_COMMAND, "EmakiDungeon 命令", List.of("ed"),
                new DungeonCommandAdapter(router, "emakidungeon.play"));
    }

    private void installPublicApi() {
        String version = getPluginMeta().getVersion();
        bridge = new ServiceBackedDungeonBridge(
                ApiStatus.ready(getName(), version, API_VERSION),
                challenge, registry, coordinator, configOf, scriptManager);
        EmakiDungeonApi.install(bridge);
    }

    private void ensurePlaceholderExpansion() {
        if (placeholderExpansion != null) {
            return;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            return;
        }
        placeholderExpansion = new DungeonPlaceholderExpansion(this, records);
        placeholderExpansion.register();
        messageService.info(LogTag.INTEGRATION, "console.papi_registered");
    }

    private void ensureBetterHudBridge() {
        if (betterHudBridge != null) {
            return;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("BetterHUD")) {
            return;
        }
        betterHudBridge = new DungeonBetterHudBridge(this, registry);
        getServer().getPluginManager().registerEvents(betterHudBridge, this);
        betterHudBridge.register();
    }

    private static final List<String> DATA_DIRECTORIES = List.of(
            "world", "examples", "gui", "lang", "editor", "snapshots", "players",
            "records", "leaderboards", "logs", "rewardbox", "pending_tickets",
            "random-dungeon" + File.separator + "instances", "edit-backups", "scripts");

    private void ensureDataDirectories() {
        for (String relative : DATA_DIRECTORIES) {
            try {
                Files.createDirectories(getDataFolder().toPath().resolve(relative));
            } catch (java.io.IOException ignored) {
                emaki.jiuwu.craft.corelib.api.debug.FailureRecorder.recordIgnoredFailure(getName(), "EmakiDungeonPlugin.java#ensure", ignored);
            }
        }
    }

    private void bootstrapInstanceRuntime() {
        WorldMounts.requireSupport();
        AppConfig appConfig = appConfigLoader.current();
        if (appConfig.debugEnabled()) {
            debugLogger().enableAll();
        }
        CoreLibHost coreLib = EmakiCoreLibApi.requireService(CoreLibHost.class);
        EmakiScheduling dispatcher = EmakiCoreLibApi.scheduling();
        File worldContainer = Bukkit.getWorldContainer();
        TemplateRepository templates = new TemplateRepository(this, messageService, getDataFolder());

        typeRegistry = new DungeonTypeRegistry((dungeon, raw) ->
                messageService.warning(null, "console.dungeon_type_unknown", Map.of(
                        "dungeon", dungeon,
                        "type", raw)));
        Map<String, DungeonConfig> configCache = new ConcurrentHashMap<>();
        List<String> dungeons = new ArrayList<>();
        templates.ensureDefaultConfigs();
        for (String dungeonId : templates.discoverDungeons()) {
            try {
                DungeonConfig loaded = templates.loadConfig(dungeonId);
                DungeonType resolved = typeRegistry.resolve(loaded.type(), dungeonId);
                configCache.put(dungeonId, loaded.withType(resolved.id()));
                dungeons.add(dungeonId);
            } catch (RuntimeException exception) {
                messageService.warning(null, "console.dungeon_config_invalid", Map.of(
                        "dungeon", dungeonId,
                        "error", String.valueOf(exception.getMessage())
                ));
            }
        }
        registerDungeonPermissions(templates.discoverDungeons());
        Function<String, DungeonConfig> configOf = configCache::get;
        this.configOf = configOf;
        Function<String, Integer> poolMaxOf = dungeonId -> {
            DungeonConfig config = configCache.get(dungeonId);
            return config == null ? null : config.poolMaxWorlds();
        };
        Function<String, Integer> warmOf = dungeonId -> {
            DungeonConfig config = configCache.get(dungeonId);
            return config == null ? null : config.poolWarmReserves();
        };
        Supplier<AppConfig> appConfigSupplier = appConfigLoader::current;

        InstanceSlotAllocator allocator = new InstanceSlotAllocator(
                appConfig.maxInstances(),
                foliaDetected(),
                appConfig.foliaHeldWorldsMax(),
                poolMaxOf
        );
        registry = new InstanceRegistry();
        auditService = new emaki.jiuwu.craft.dungeon.audit.AuditService(
                getDataFolder(), appConfigSupplier, messageService);
        performanceMonitor = new emaki.jiuwu.craft.dungeon.monitor.PerformanceMonitor(
                this, dispatcher, registry, messageService, auditService, appConfigSupplier);
        scriptManager = new emaki.jiuwu.craft.dungeon.script.ScriptRuntimeManager(
                this, messageService, debugLogger(), appConfigSupplier, configOf,
                registry, getDataFolder(), auditService);
        scriptManager.startup();
        DestroyArbiter arbiter = new DestroyArbiter();
        InstancesStore store = new InstancesStore(this, messageService, dispatcher, getDataFolder());
        WorldNames names = new WorldNames(worldContainer);
        WorldCloner cloner = new WorldCloner(this, dispatcher, worldContainer);
        WorldDisposer disposer = new WorldDisposer(this, dispatcher, worldContainer);
        EditorStateStore editorStates =
                new emaki.jiuwu.craft.dungeon.editor.EditorStateStore(this, messageService, getDataFolder());
        editorStates.loadAll(templates.discoverDungeons());
        WorldPool pool = new WorldPool(this, dispatcher, worldContainer, templates, names, cloner, disposer,
                allocator, registry, store, poolMaxOf, warmOf, editorStates::generationOf, foliaDetected(),
                messageService);
        pool.bindAudit(auditService);
        if (foliaDetected() && !getServer().getWorlds().isEmpty()) {
            pool.openPrewarm();
        }

        teleportGuard = new TeleportGuard(messageService, registry);
        SnapshotsStore snapshotsStore = new SnapshotsStore(this, dispatcher, getDataFolder());
        PlayersDataStore playersDataStore = new PlayersDataStore(this, messageService, dispatcher,
                getDataFolder(), appConfig.globalChatDefault());
        snapshots = new SnapshotManager(snapshotsStore, playersDataStore, messageService, this, dispatcher);

        LimitService limitService =
                new emaki.jiuwu.craft.dungeon.limit.LimitService(playersDataStore, configOf,
                        appConfigSupplier, debugLogger(), (dungeonId, period) -> {
                            debugLogger().logRaw("dungeon", (UUID) null,
                                    "daily_reset | dungeon=" + dungeonId + " | period=" + period);
                            if (scriptManager != null) {
                                scriptManager.fireTrigger(
                                        TriggerType.onDailyReset,
                                        null, dungeonId, Map.of("period", period));
                            }
                        });
        leaderboard = new emaki.jiuwu.craft.dungeon.leaderboard.LeaderboardStore(
                this, dispatcher, getDataFolder());
        records = new emaki.jiuwu.craft.dungeon.placeholder.DungeonRecordStore(
                this, dispatcher, getDataFolder());
        emaki.jiuwu.craft.dungeon.rewardbox.RewardBoxStore rewardBoxStore =
                new emaki.jiuwu.craft.dungeon.rewardbox.RewardBoxStore(this, messageService, dispatcher, getDataFolder());

        String chatBackendId = ChatBackendRegistry.normalize(appConfig.chatPlugin());
        PartiesStore partiesStore = null;
        PartyService candidateParties = null;
        if (!TeamBackendRegistry.isExternal(TeamBackendRegistry.normalize(appConfig.teamPlugin()))) {
            PartiesStore candidateStore = new PartiesStore(this, messageService, dispatcher, getDataFolder());
            candidateParties = new PartyService(this, dispatcher, messageService, debugLogger(), candidateStore,
                    appConfig.partyMaxSize(), appConfig.partyInviteMode(), allocator::isPartyBusy);
            candidateParties.bindScriptManager(scriptManager);
            candidateParties.bindChatSessions(new DungeonChatSessionSync(appConfig.chatAdapterSessionId()));
            partiesStore = candidateStore;
        }
        TeamAccess.bindPartyService(candidateParties);
        TeamAccess.configure(appConfig.teamPlugin(), appConfig.chatPlugin(), messageService);
        ChatBackend chatBackend = ChatBackendRegistry.create(chatBackendId, messageService);
        if (!TeamAccess.available()) {
            parties = candidateParties;
        }
        if (appConfig.teamAdapterListenLifecycle() && TeamAccess.available()) {
            TeamLifecycleRegistry.register(TeamAccess.backendId(), this, new TeamLifecycleHook() {
                @Override
                public void onMemberJoin(UUID teamId, UUID playerId) {
                    if (challenge != null) {
                        challenge.onPartyChanged(teamId);
                    }
                }

                @Override
                public void onMemberLeave(UUID teamId, UUID playerId) {
                    if (challenge != null) {
                        challenge.onPartyChanged(teamId);
                    }
                }

                @Override
                public void onTeamDisband(UUID teamId) {
                    if (challenge != null) {
                        challenge.onPartyChanged(teamId);
                    }
                }
            });
        }
        if (appConfig.databaseBackend()) {
            PlayerDomainRepository repository = coreLib.getService(PlayerDomainRepository.class);
            PlayerDataLease lease = coreLib.getService(PlayerDataLease.class);
            SharedStateRepository sharedState = coreLib.getService(SharedStateRepository.class);
            if (repository == null || lease == null || sharedState == null) {
                throw new IllegalStateException(
                        "storage.backend=database 但 EmakiCoreLib 数据库服务不可用; 请启用 database.yml 的 enabled 并检查启动日志");
            }
            playersDataStore.attachDatabase(repository, lease);
            records.attachDatabase(repository, lease);
            rewardBoxStore.attachDatabase(repository, lease);
            leaderboard.attachSharedState(sharedState);
            if (partiesStore != null) {
                partiesStore.attachSharedState(sharedState);
            }
        }
        if (parties != null) {
            TeamAccess.bindPartyService(parties);
            parties.start();
        }
        ensurePlaceholderExpansion();

        recovery = new RecoveryService(snapshots, registry, messageService, debugLogger(),
                teleportGuard::permit, appConfigSupplier, this, dispatcher);
        recovery.bindScriptManager(scriptManager);
        recovery.bindAudit(auditService);

        coordinator = new InstanceCoordinator(this, dispatcher, pool, disposer, allocator, registry, arbiter,
                store, messageService, debugLogger(), recovery::evacuate);
        coordinator.bindScriptManager(scriptManager);
        coordinator.bindAudit(auditService);

        hud = new InstanceHudService(this, dispatcher, registry, configOf, languageLoader);
        hud.start();

        matchmaking = new MatchmakingService(this, dispatcher, messageService,
                templates, appConfigSupplier);
        matchmaking.start();

        guiService = new GuiService(this, EmakiCoreLibApi.scheduling(), coreLib.asyncTaskScheduler(),
                coreLib.performanceMonitor(), coreLib.guiBackend());
        emaki.jiuwu.craft.dungeon.editor.GuiResourceReleaser.release(this);
        guiTemplates = new emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader(this);
        guiTemplates.load();
        chatInputService = new ChatInputService(this, EmakiCoreLibApi.scheduling());
        editorService = new emaki.jiuwu.craft.dungeon.editor.EditorService(this, dispatcher, messageService,
                chatInputService, cloner, disposer, templates, editorStates, worldContainer, getDataFolder());
        editorService.bindPool(pool);
        editorService.bindConfigCache(configCache);
        editorService.bindTypeRegistry(typeRegistry);
        EditorGui editorGui =
                new emaki.jiuwu.craft.dungeon.editor.EditorGui(this, editorService, messageService,
                        chatInputService);
        editorGui.bindTemplates(() -> guiTemplates);
        editorService.bindGui(editorGui);
        var moduleMarkers = new emaki.jiuwu.craft.dungeon.editor.EditorModuleMarkers(
                this, dispatcher, messageService,
                EmakiCoreLibApi.requireService(CoreLibHost.class).textDisplayService());
        editorService.bindMarkers(moduleMarkers);
        if (randomService != null) {
            randomService.bindDomains(editorService.domains());
        }
        TicketService ticketService = new TicketService(this, dispatcher, getDataFolder());
        ChallengeGuiService challengeGui = new ChallengeGuiService(this, guiService, languageLoader);
        challenge = new ChallengeService(this, dispatcher, messageService, languageLoader, debugLogger(),
                allocator, pool, registry, snapshots, challengeGui, configOf, teleportGuard::permit);
        challenge.bindLimitService(limitService);
        challenge.bindScriptManager(scriptManager);
        challenge.bindAudit(auditService);
        challenge.bindMonitor(performanceMonitor);
        challenge.bindTicketService(ticketService);
        challenge.bindAppConfig(appConfigSupplier);
        challenge.start();
        editorService.bindChallenge(challenge);
        exitService = new emaki.jiuwu.craft.dungeon.exit.InstanceExitService(this, dispatcher,
                messageService, chatInputService, recovery, snapshots, coordinator,
                registry);

        ActionBridge actionBridge =
                new ActionBridge(this, appConfigSupplier, registry, messageService);
        TempItemManager tempItemManager =
                new TempItemManager(messageService, debugLogger());
        RewardChestService rewardChests =
                new emaki.jiuwu.craft.dungeon.drop.RewardChestService(registry, messageService);
        this.rewardChests = rewardChests;
        rewardBox = new emaki.jiuwu.craft.dungeon.rewardbox.RewardBoxService(
                rewardBoxStore, messageService, appConfigSupplier);
        rewardBox.loadGuiConfig(this);
        rewardBoxGui = new emaki.jiuwu.craft.dungeon.rewardbox.RewardBoxGui(rewardBox, messageService);
        DropRouter dropRouter =
                new emaki.jiuwu.craft.dungeon.drop.DropRouter(registry, messageService,
                        rewardChests, rewardBox, configOf, this, dispatcher);
        MessageIsolation isolation =
                new emaki.jiuwu.craft.dungeon.isolation.MessageIsolation(registry, playersDataStore, messageService);
        stateService = new PlayerStateService(this, dispatcher, coordinator, registry,
                recovery, messageService, debugLogger(), configOf, languageLoader);
        stateService.bindScriptManager(scriptManager);
        stateService.start();
        regionTracker = new RegionTracker(this, dispatcher, registry);
        regionTracker.bindDebug(debugLogger());
        scoreTracker = new emaki.jiuwu.craft.dungeon.score.ScoreTracker();
        coordinator.bindScoreTracker(scoreTracker);
        coordinator.bindDropCleanup(instanceId -> rewardChests.remove(instanceId));
        coordinator.bindStateCleanup(stateService::removeInstance);
        recovery.bindStaging(rewardChests::clearStaging);
        settlement = new emaki.jiuwu.craft.dungeon.settlement.SettlementService(
                this, dispatcher, registry, scoreTracker, snapshots, recovery,
                rewardChests, leaderboard, coordinator,
                new emaki.jiuwu.craft.dungeon.settlement.SettlementCommandRunner(debugLogger()),
                rewardBox, messageService, debugLogger(), configOf, records);
        settlement.bindActionBridge(actionBridge);
        settlement.bindScriptManager(scriptManager);
        settlement.bindAudit(auditService);
        stateService.bindSettlement(settlement);
        this.actionBridge = actionBridge;

        recovery.bindActionBridge(actionBridge);
        recovery.bindTempItems(tempItemManager);
        stateService.bindActionBridge(actionBridge);
        coordinator.bindActionBridge(actionBridge);
        challenge.bindActionBridge(actionBridge);
        challenge.bindInstanceHooks(
                instance -> buildFlowRuntime(instance, stateService, actionBridge, tempItemManager),
                stateService, tempItemManager);

        commandGuard = new CommandGuard(this, messageService, debugLogger(), registry,
                appConfigSupplier, configOf);
        commandGuard.bindScriptManager(scriptManager);
        commandGuard.installCommandMap();

        boundaryGuard = new BoundaryGuard(this, dispatcher, registry, teleportGuard, messageService);
        boundaryGuard.start();
        regionTracker.start();

        router = new DungeonCommandRouter(this, messageService, challenge, recovery, snapshots,
                chatInputService, templates, coordinator, registry, isolation);
        router.bindOperations(limitService, leaderboard, configOf);
        router.bindAdmin(pool, allocator, () -> reloadTemplates(templates, configCache, pool));
        router.bindAudit(auditService);
        router.bindRewardBox(rewardBoxGui);
        router.bindEditor(editorService);
        router.bindExitService(exitService);
        router.bindMatchmaking(matchmaking);
        router.bindStateService(stateService);
        if (parties != null) {
            router.bindPartyCommands(new PartyCommandSupport(messageService, challenge, parties,
                    templates, appConfigSupplier));
        }
        var randomService = new emaki.jiuwu.craft.dungeon.random.RandomDungeonService(
                this, dispatcher, messageService,
                getDataFolder(), worldContainerOf(), disposer, registry,
                new emaki.jiuwu.craft.dungeon.world.WorldNames(worldContainerOf()),
                instance -> buildFlowRuntime(instance, stateService, actionBridge, tempItemManager),
                stateService::register);
        randomService.bindConfigOf(configCache::get);
        randomService.bindGlobalLimits(appConfigLoader.current().generationLimits());
        randomService.bindPreviewMaxCopies(appConfigLoader.current().buildPreviewMaxCopies());
        randomService.bindDebug(debugLogger(), () -> debugLogger().shouldLog("dungeon", (UUID) null));
        editorService.bindBackupKeep(appConfigLoader.current().editorBackupKeep());
        editorService.bindRandomService(() -> randomService);
        editorService.bindDungeonConfig(configCache::get);
        var randomCommands = new emaki.jiuwu.craft.dungeon.random.command.RandomCommands(
                randomService, messageService);
        router.bindRandom(randomCommands);
        router.bindDebug(debugCommand());
        randomService.loadAll();
        this.randomService = randomService;
        var captureGui = new emaki.jiuwu.craft.dungeon.random.template.CaptureGui(
                this, randomService.captures(), messageService, chatInputService);
        captureGui.bindConfigSupplier(randomService::configFor);
        captureGui.bindEditorRefresh(editorService::refreshMarkersOf);
        captureGui.bindTemplates(guiTemplates);
        var captureMarkers = new emaki.jiuwu.craft.dungeon.random.template.CaptureMarkers(
                this, dispatcher, moduleMarkers, randomService::storeOf);
        captureMarkers.bindDebug(debugLogger());
        randomService.captures().bindRefreshHook(captureMarkers::refresh);
        randomService.captures().bindMarkerRenderer(moduleMarkers);
        moduleMarkers.bindStoreProvider(randomService::storeOf);
        randomCommands.bindGui(captureGui);
        getServer().getPluginManager().registerEvents(captureGui, this);
        getServer().getPluginManager().registerEvents(
                new emaki.jiuwu.craft.dungeon.random.template.CaptureInteractListener(
                        randomService.captures(), captureGui), this);

        DungeonRecordStore recordStore = records;
        DungeonLifecycleListener lifecycleListener =
                new DungeonLifecycleListener(recovery, scriptManager, ticketService, playerId -> {
                    recordStore.unload(playerId);
                    playersDataStore.unload(playerId);
                    rewardBoxStore.unload(playerId);
                });
        getServer().getPluginManager().registerEvents(lifecycleListener, this);
        getServer().getPluginManager().registerEvents(guiService, this);
        getServer().getPluginManager().registerEvents(chatInputService, this);
        getServer().getPluginManager().registerEvents(editorService, this);
        getServer().getPluginManager().registerEvents(editorGui, this);
        getServer().getPluginManager().registerEvents(
                new emaki.jiuwu.craft.dungeon.editor.EditorInteractListener(editorService, editorGui), this);
        getServer().getPluginManager().registerEvents(
                new DungeonChatListener(isolation, languageLoader.getMessage("party.chat_format"),
                        chatBackend, appConfig.chatAdapterSessionId()), this);
        getServer().getPluginManager().registerEvents(commandGuard, this);
        getServer().getPluginManager().registerEvents(teleportGuard, this);
        getServer().getPluginManager().registerEvents(
                new PlayerStateListener(registry, stateService), this);
        deathContextRegistration = EmakiCoreLibApi.registerDeathContext(this,
                new DungeonDeathContextProvider(registry, stateService));
        getServer().getPluginManager().registerEvents(
                new FlowEventListeners(registry, scriptManager), this);
        for (var mobDeathListener : MobDeathListener.sources(registry)) {
            getServer().getPluginManager().registerEvents(mobDeathListener, this);
        }
        getServer().getPluginManager().registerEvents(new FlowPlayerListener(registry), this);
        for (var mobFlowListener : FlowMobListener.sources(registry)) {
            getServer().getPluginManager().registerEvents(mobFlowListener, this);
        }
        flowModuleListener = new FlowModuleListener(this, dispatcher, registry, stateService,
                rewardChests, chatInputService, messageService);
        flowModuleListener.start();
        getServer().getPluginManager().registerEvents(flowModuleListener, this);
        getServer().getPluginManager().registerEvents(
                new emaki.jiuwu.craft.dungeon.script.TriggerBridge(scriptManager), this);
        getServer().getPluginManager().registerEvents(
                new emaki.jiuwu.craft.dungeon.score.CombatDataListener(registry, scoreTracker), this);
        getServer().getPluginManager().registerEvents(dropRouter, this);
        getServer().getPluginManager().registerEvents(rewardChests, this);
        getServer().getPluginManager().registerEvents(rewardBoxGui, this);
        getServer().getPluginManager().registerEvents(isolation, this);
        if (foliaDetected()) {
            getServer().getPluginManager().registerEvents(new WorldPrewarmGate(pool), this);
        }

        actionBridge.registerAll();

        for (String dungeonId : dungeons) {
            try {
                templates.ensureFlowFile(dungeonId);
            } catch (IOException exception) {
                messageService.warning(null, "console.flow_file_failed", Map.of(
                        "dungeon", dungeonId,
                        "error", String.valueOf(exception.getMessage())
                ));
            }
        }

        editorService.sweepLeftoverWorlds();
        coordinator.startupScan();
        coordinator.warmupAll(dungeons);
        coordinator.startInspection();
    }

    private void reloadTemplates(TemplateRepository templates,
            Map<String, DungeonConfig> configCache,
            WorldPool pool) {
        languageLoader.load();
        appConfigLoader.load();
        emaki.jiuwu.craft.dungeon.editor.GuiResourceReleaser.release(this);
        if (guiTemplates != null) {
            guiTemplates.load();
        }
        templates.ensureDefaultConfigs();
        for (String dungeonId : templates.discoverDungeons()) {
            try {
                DungeonConfig loaded = templates.loadConfig(dungeonId);
                DungeonType resolved = typeRegistry.resolve(loaded.type(), dungeonId);
                configCache.put(dungeonId, loaded.withType(resolved.id()));
            } catch (RuntimeException exception) {
                messageService.warning(null, "console.dungeon_config_invalid", Map.of(
                        "dungeon", dungeonId,
                        "error", String.valueOf(exception.getMessage())
                ));
            }
        }
        registerDungeonPermissions(templates.discoverDungeons());
        if (randomService != null) {
            randomService.bindGlobalLimits(appConfigLoader.current().generationLimits());
            randomService.bindPreviewMaxCopies(appConfigLoader.current().buildPreviewMaxCopies());
            editorService.bindBackupKeep(appConfigLoader.current().editorBackupKeep());
            randomService.reloadConfig();
        }
        if (pool != null) {
            for (String dungeonId : templates.discoverDungeons()) {
                pool.resetReserves(dungeonId);
            }
        }
    }

    private void registerDungeonPermissions(Collection<String> dungeonIds) {
        PluginManager pluginManager = getServer().getPluginManager();
        for (String dungeonId : dungeonIds) {
            String node = "emakidungeon.dungeon." + dungeonId;
            if (pluginManager.getPermission(node) == null) {
                pluginManager.addPermission(new org.bukkit.permissions.Permission(
                        node,
                        "EmakiDungeon 副本 " + dungeonId + " 的进入许可",
                        PermissionDefault.TRUE));
            }
            registeredDungeonPermissions.add(node);
        }
        registeredDungeonPermissions.removeIf(node -> {
            if (dungeonIds.contains(node.substring("emakidungeon.dungeon.".length()))) {
                return false;
            }
            Permission registered = pluginManager.getPermission(node);
            if (registered == null
                    || registered.getDefault() != PermissionDefault.TRUE) {
                return false;
            }
            pluginManager.removePermission(registered);
            return true;
        });
    }

    private FlowRuntime buildFlowRuntime(
            DungeonInstance instance,
            PlayerStateService stateService,
            ActionBridge actionBridge,
            TempItemManager tempItemManager) {
        var flowLoader = new emaki.jiuwu.craft.dungeon.flow.FlowLoader();
        FlowDefinition definition;
        File flowFile = WorldFolders
                .dataDir(worldContainerOf(), instance.instanceId())
                .resolve("flow.yml").toFile();
        File templateFlow = new File(new File(getDataFolder(), "world"),
                instance.dungeonId() + File.separator + "flow.yml");
        File loadedFlow = flowFile.isFile() ? flowFile : templateFlow;
        try {
            definition = flowLoader.load(loadedFlow);
            for (String flowWarning : flowLoader.warnings()) {
                debugLogger().logRaw("dungeon", (java.util.UUID) null, "flow warning | " + flowWarning);
            }
            for (var flowError : flowLoader.errors()) {
                messageService.warning(null, flowError.langKey(),
                        Map.of("instance", instance.instanceId(), "detail", flowError.detail()));
            }
        } catch (RuntimeException exception) {
            messageService.warning(null, "console.flow_load_failed", Map.of(
                    "instance", instance.instanceId(),
                    "error", String.valueOf(exception.getMessage())
            ));
            definition = new emaki.jiuwu.craft.dungeon.flow.FlowDefinition();
        }
        var adjudicator = new emaki.jiuwu.craft.dungeon.flow.Adjudicator(
                new emaki.jiuwu.craft.dungeon.flow.ConditionEvaluator(),
                new emaki.jiuwu.craft.dungeon.flow.TriggerCounter());
        var runtime = new emaki.jiuwu.craft.dungeon.flow.FlowRuntime(
                instance, definition, adjudicator, messageService, teleportGuard::permit,
                this, EmakiCoreLibApi.scheduling());
        var gateController = new emaki.jiuwu.craft.dungeon.flow.GateController(this, instance, debugLogger());
        var waveController = new emaki.jiuwu.craft.dungeon.flow.WaveController(
                this, EmakiCoreLibApi.scheduling(), instance,
                new emaki.jiuwu.craft.dungeon.flow.MobSource(debugLogger()), debugLogger(), configOf);
        gateController.bindWaveController(waveController);
        var controllers = new emaki.jiuwu.craft.dungeon.flow.GameplayControllers(
                this, instance, messageService, chatInputService, debugLogger(),
                gateController, waveController);
        controllers.bindHandlers(
                reason -> stateService.fail(instance, reason),
                (itemId, amount) -> dispatchTempItemGrant(instance, itemId, amount, tempItemManager));
        controllers.bindSettlementHandlers(
                cause -> settlement.beginComplete(instance, cause),
                (optionCase, endingId) -> settlement.onEnding(instance, optionCase, endingId));
        controllers.bindRewardChests(rewardChests);
        controllers.bindExitService(exitService);
        waveController.bindListeners(
                (spawnId, wave) -> {
                    actionBridge.dispatch("dungeon_wave_start", null, Map.of(
                            "instanceId", instance.instanceId(),
                            "spawnId", spawnId,
                            "wave", String.valueOf(wave)
                    ));
                    if (scriptManager != null) {
                        scriptManager.fireTrigger(
                                TriggerType.onWaveStart,
                                instance.instanceId(), instance.dungeonId(),
                                Map.of("spawnId", spawnId, "wave", String.valueOf(wave)));
                    }
                },
                (gateId, condition) -> {
                    actionBridge.dispatch("dungeon_gate_open", null, Map.of(
                            "instanceId", instance.instanceId(),
                            "gateId", gateId,
                            "condition", condition
                    ));
                    emaki.jiuwu.craft.dungeon.instance.EventFire.fire(
                            new emaki.jiuwu.craft.dungeon.api.event.DungeonGateOpenEvent(
                                    instance.instanceId(), instance.dungeonId(), gateId, condition));
                },
                roomId -> {
                    actionBridge.dispatch("dungeon_room_clear", null, Map.of(
                            "instanceId", instance.instanceId(),
                            "roomId", roomId
                    ));
                    emaki.jiuwu.craft.dungeon.instance.EventFire.fire(
                            new emaki.jiuwu.craft.dungeon.api.event.DungeonRoomClearEvent(
                                    instance.instanceId(), instance.dungeonId(), roomId));
                });
        runtime.bindControllers(controllers);
        runtime.bindStateHook(stateService::onPlayerDeath);
        runtime.bindDebug(debugLogger());
        runtime.bindScore(scoreTracker);
        if (scriptManager != null) {
            runtime.bindScript(scriptManager.sink());
            waveController.bindTriggerSink(scriptManager);
            scriptManager.createSession(instance, runtime, controllers);
        }
        return runtime;
    }

    private void dispatchTempItemGrant(DungeonInstance instance, String itemId, int amount,
            TempItemManager tempItemManager) { new EmakiDungeonPluginDelegate(this).dispatchTempItemGrant(instance, itemId, amount, tempItemManager); }

    private File worldContainerOf() { return new EmakiDungeonPluginDelegate(this).worldContainerOf(); }

    private static boolean foliaDetected() { return EmakiDungeonPluginDelegate.foliaDetected(); }
}
