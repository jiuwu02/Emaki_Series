package emaki.jiuwu.craft.dummy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.bukkit.command.CommandSender;

import emaki.jiuwu.craft.corelib.api.CoreLibHost;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.async.AsyncFileAccess;
import emaki.jiuwu.craft.corelib.api.debug.DebugCommand;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.plugin.AbstractConfigurableEmakiPlugin;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccessProvider;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.dummy.command.DummyCommandAdapter;
import emaki.jiuwu.craft.dummy.command.DummyCommandRouter;
import emaki.jiuwu.craft.dummy.config.AppConfig;
import emaki.jiuwu.craft.dummy.listener.ServerEventBridge;
import emaki.jiuwu.craft.dummy.log.DummyLogger;
import emaki.jiuwu.craft.dummy.log.LogLevel;
import emaki.jiuwu.craft.dummy.scenario.ScenarioEngine;
import emaki.jiuwu.craft.dummy.session.DummyManager;
import emaki.jiuwu.craft.dummy.transport.DummyTransport;
import emaki.jiuwu.craft.dummy.transport.mcpl.McplTransport;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;

import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.log.LogTags;

public class EmakiDummyPlugin extends AbstractConfigurableEmakiPlugin<AppConfig> implements MessageAccessProvider {

    private static final String ROOT_COMMAND = "edummy";
    private static final Set<String> DEBUG_MODULES = Set.of("dummy");
    private static final int RECONCILE_PERIOD_TICKS = 100;
    private static final int PICKUP_PERIOD_TICKS = 10;

    private final AtomicBoolean shutdownStarted = new AtomicBoolean(false);

    private YamlConfigLoader<AppConfig> appConfigLoader;
    private LanguageAccess languageLoader;
    private MessageAccess messageService;
    private DebugCommand debugCommand;
    private DummyLogger dummyLogger;
    private DummyManager manager;
    private ScenarioEngine engine;
    private AsyncFileAccess.FileScope fileScope;
    private ServerEventBridge bridge;
    private DummyCommandRouter router;
    private boolean runtimeInitialized;
    private EmakiScheduling scheduling;
    private TaskToken movementTask;
    private TaskToken scenarioTask;
    private TaskToken reconcileTask;
    private TaskToken pickupTask;

    public EmakiDummyPlugin() {
        super(AppConfig::defaults);
    }

    @Override
    public void onEnable() {
        shutdownStarted.set(false);
        languageLoader = EmakiCoreLibApi.createModuleLanguageAccess(this);
        languageLoader.load();
        messageService = EmakiCoreLibApi.createModuleMessageAccess(this, languageLoader, "EmakiDummy");
        setDebugLogger(EmakiCoreLibApi.createModuleDebugLogger(this, languageLoader));
        debugCommand = new DebugCommand(debugLogger(), DEBUG_MODULES, getName());
        appConfigLoader = new YamlConfigLoader<>(this, "config.yml", "config.yml", AppConfig::defaults,
                AppConfig::parse, "console.loader_config_load_error", "version");
        appConfigLoader.load();
        AppConfig appConfig = appConfigLoader.current();
        messageService.info(LogTag.STARTUP, "console.plugin_starting");
        try {
            Files.createDirectories(dataPath("logs", "dummy"));
        } catch (java.io.IOException failure) {
            messageService.warning(LogTag.STARTUP, "console.config_issue", Map.of(
                    "detail", "无法创建 Dummy 日志目录: " + String.valueOf(failure.getMessage())));
        }
        dummyLogger = new DummyLogger(dataPath("logs", "dummy"), appConfig.logRetentionDays(),
                appConfig.perDummyLogFiles(), key -> LogTags.head(this, key));
        int removed = dummyLogger.open();
        if (removed > 0) {
            messageService.info(null, "console.log_retention_removed", Map.of("count", removed));
        }
        DummyTransport transport = new McplTransport();
        EmakiScheduling dispatcher = null;
        AsyncFileAccess.FileScope scope = null;
        try {
            CoreLibHost coreLib = EmakiCoreLibApi.requireService(CoreLibHost.class);
            dispatcher = EmakiCoreLibApi.scheduling();
            debugLogger().setFallbackLoader(coreLib.languageLoader());
            scope = coreLib.asyncFileScope(this);
        } catch (RuntimeException failure) {
            dummyLogger.log(LogLevel.ERROR, "runtime",
                    "corelib_services_unavailable reason=" + failure.getMessage());
        }
        fileScope = scope;
        scheduling = dispatcher;
        manager = new DummyManager(this, this::appConfig, dummyLogger, transport, dispatcher);
        Path dataDirectory = getDataFolder().getAbsoluteFile().toPath();
        Path serverRoot = dataDirectory.getParent().getParent();
        engine = new ScenarioEngine(this::appConfig, manager, dummyLogger, serverRoot, scope);
        bridge = new ServerEventBridge(this, manager, dummyLogger, engine);
        engine.bridge(bridge);
        getServer().getPluginManager().registerEvents(bridge, this);
        extractScenarios();
        int loaded = engine.reload(dataPath("scenarios"));
        messageService.info(null, "console.scenarios_loaded", Map.of("count", loaded));
        for (String failure : engine.loadFailures()) {
            int separator = failure.indexOf(": ");
            String file = separator >= 0 ? failure.substring(0, separator) : failure;
            String reason = separator >= 0 ? failure.substring(separator + 2) : "";
            messageService.warning(null, "console.scenario_load_failed",
                    Map.of("file", file, "reason", reason));
        }
        router = new DummyCommandRouter(messageService, manager, engine, debugCommand);
        registerCommandHandler();
        startTimers(appConfig);
        runtimeInitialized = true;
        messageService.info(LogTag.STARTUP, "console.plugin_started", Map.of(
                "mode", appConfig.connectionMode(),
                "host", "velocity".equalsIgnoreCase(appConfig.connectionMode())
                        ? appConfig.velocityHost()
                        : appConfig.host(),
                "port", "velocity".equalsIgnoreCase(appConfig.connectionMode())
                        ? appConfig.velocityPort()
                        : appConfig.port()));
    }

    @Override
    public void onDisable() {
        if (!shutdownStarted.compareAndSet(false, true)) {
            return;
        }
        cancelTask(movementTask);
        cancelTask(scenarioTask);
        cancelTask(reconcileTask);
        cancelTask(pickupTask);
        movementTask = null;
        scenarioTask = null;
        reconcileTask = null;
        pickupTask = null;
        AsyncFileAccess.FileScope scope = fileScope;
        fileScope = null;
        if (scope != null) {
            AsyncFileAccess.DrainResult result = scope.sealAndDrain(2L, TimeUnit.SECONDS);
            if (!result.drained() && dummyLogger != null) {
                dummyLogger.log(LogLevel.ERROR, "runtime",
                        "async_file_drain_timeout pending=" + result.pendingOperations());
            }
        }
        if (engine != null) {
            engine.shutdown();
            engine.tick();
            engine = null;
        }
        if (manager != null) {
            manager.stopAll();
            manager.closeTransport();
            manager = null;
        }
        bridge = null;
        router = null;
        if (dummyLogger != null) {
            dummyLogger.close();
            dummyLogger = null;
        }
        runtimeInitialized = false;
        if (messageService != null) {
            messageService.info(LogTag.SHUTDOWN, "console.plugin_stopped");
        }
        debugCommand = null;
        setDebugLogger(null);
    }

    @Override
    public YamlConfigLoader<AppConfig> appConfigLoader() {
        return appConfigLoader;
    }

    public MessageAccess messageService() {
        return messageService;
    }

    public DebugCommand debugCommand() {
        return debugCommand;
    }

    public LanguageAccess languageLoader() {
        return languageLoader;
    }

    public DummyManager dummyManager() {
        return manager;
    }

    public ScenarioEngine scenarioEngine() {
        return engine;
    }

    public boolean runtimeInitialized() {
        return runtimeInitialized;
    }

    private void registerCommandHandler() {
        registerCommand(ROOT_COMMAND, "EmakiDummy 命令", List.of("edm"),
                new DummyCommandAdapter(router, "emakidummy.use"));
    }

    private void startTimers(AppConfig appConfig) {
        if (scheduling == null) {
            dummyLogger.log(LogLevel.ERROR, "runtime", "timers_unscheduled reason=dispatcher_unavailable");
            return;
        }
        long movementPeriod = Math.max(1, appConfig.movementIntervalTicks());
        long scenarioPeriod = Math.max(1, appConfig.scenarioPollIntervalTicks());
        TaskToken movement = scheduling.runGlobalTimer(this, manager::tickWalks, movementPeriod, movementPeriod);
        TaskToken pickup = scheduling.runGlobalTimer(this, manager::tickPickup,
                PICKUP_PERIOD_TICKS, PICKUP_PERIOD_TICKS);
        TaskToken scenario = scheduling.runGlobalTimer(this, this::tickScenario, scenarioPeriod, scenarioPeriod);
        TaskToken reconcile = scheduling.runGlobalTimer(this, manager::tickReconcile,
                RECONCILE_PERIOD_TICKS, RECONCILE_PERIOD_TICKS);
        if (movement.cancelled() || pickup.cancelled() || scenario.cancelled() || reconcile.cancelled()) {
            cancelTask(movement);
            cancelTask(pickup);
            cancelTask(scenario);
            cancelTask(reconcile);
            dummyLogger.log(LogLevel.ERROR, "runtime", "timers_unscheduled reason=executor_rejected");
            return;
        }
        movementTask = movement;
        pickupTask = pickup;
        scenarioTask = scenario;
        reconcileTask = reconcile;
    }

    private void tickScenario() {
        ScenarioEngine activeEngine = engine;
        if (activeEngine == null) {
            return;
        }
        activeEngine.tick();
        ScenarioEngine.CompletedResult completed = activeEngine.drainCompleted();
        if (completed == null || messageService == null) {
            return;
        }
        CommandSender recipient = activeEngine.drainRecipient();
        if (recipient == null) {
            return;
        }
        messageService.send(recipient, "command.scenario.result", Map.of(
                "id", completed.id(),
                "result", completed.result(),
                "passed", completed.passed(),
                "failed", completed.failed(),
                "elapsed", completed.elapsedMs()));
    }

    private void extractScenarios() {
        Path directory = dataPath("scenarios");
        try {
            Files.createDirectories(directory);
        } catch (IOException failure) {
            messageService.warning(null, "console.scenario_load_failed", Map.of(
                    "file", "scenarios", "reason", String.valueOf(failure.getMessage())));
            return;
        }
        for (String resource : YamlFiles.listResourcePaths(this, "scenarios")) {
            String fileName = Path.of(resource).getFileName().toString();
            Path target = directory.resolve(fileName);
            try (InputStream bundled = getResource(resource)) {
                if (bundled == null) {
                    continue;
                }
                Files.copy(bundled, target, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException failure) {
                messageService.warning(null, "console.scenario_load_failed", Map.of(
                        "file", fileName, "reason", String.valueOf(failure.getMessage())));
            }
        }
    }

    private static void cancelTask(TaskToken task) {
        if (task != null) {
            task.cancel();
        }
    }
}
