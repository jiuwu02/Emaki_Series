package emaki.jiuwu.craft.structure;

import emaki.jiuwu.craft.corelib.api.text.ConsoleOutputs;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckLifecycleSupport;
import emaki.jiuwu.craft.corelib.api.debug.DebugCommand;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.metrics.MetricsRegistration;
import emaki.jiuwu.craft.corelib.api.plugin.AbstractConfigurableEmakiPlugin;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccessProvider;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.structure.api.EmakiStructureApi;
import emaki.jiuwu.craft.structure.command.StructureCommandAdapter;
import emaki.jiuwu.craft.structure.command.StructureCommandRouter;
import emaki.jiuwu.craft.structure.config.AppConfig;
import emaki.jiuwu.craft.structure.config.StructureConfigPrecheckContributor;
import emaki.jiuwu.craft.structure.furniture.FurnitureSidecarRepository;
import emaki.jiuwu.craft.structure.generate.GenerationService;
import emaki.jiuwu.craft.structure.apiimpl.ServiceBackedStructureBridge;
import emaki.jiuwu.craft.structure.integration.furniture.StructureFurnitureEventSubscriber;
import emaki.jiuwu.craft.structure.multiblock.MultiblockService;
import emaki.jiuwu.craft.structure.multiblock.listener.BlockChangeDetectListener;
import emaki.jiuwu.craft.structure.multiblock.listener.MultiblockInteractListener;
import emaki.jiuwu.craft.structure.rollback.RollbackService;
import emaki.jiuwu.craft.structure.selection.SelectionManager;
import emaki.jiuwu.craft.structure.spawn.SpawnSidecarRepository;
import emaki.jiuwu.craft.structure.template.StructureTemplateCache;
import emaki.jiuwu.craft.structure.template.TemplateRepository;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import org.bukkit.event.HandlerList;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.structure.log.StructureLogTag;

public class EmakiStructurePlugin extends AbstractConfigurableEmakiPlugin<AppConfig> implements MessageAccessProvider {

    private static final String MODULE = "structure";
    private static final String ROOT_COMMAND = "estructure";
    private static final Set<String> DEBUG_MODULES = Set.of(MODULE);

    private static final String STARTUP_ASCII = """
 ______  __    __  ______  __  __   __  ______  ______  ______  __  __  ______  ______  __  __  ______  ______
/\\  ___\\/\\ "-./  \\/\\  __ \\/\\ \\/ /  /\\ \\/\\  ___\\/\\__  _\\/\\  == \\/\\ \\/\\ \\/\\  ___\\/\\__  _\\/\\ \\/\\ \\/\\  == \\/\\  ___\\
\\ \\  __\\\\ \\ \\-./\\ \\ \\  __ \\ \\  _"-.\\ \\ \\ \\___  \\/_/\\ \\/\\ \\  __<\\ \\ \\_\\ \\ \\ \\___\\/_/\\ \\/\\ \\ \\_\\ \\ \\  __<\\ \\  __\\
 \\ \\_____\\ \\_\\ \\ \\_\\ \\_\\ \\_\\ \\_\\ \\_\\\\ \\_\\/\\_____\\ \\ \\_\\ \\ \\_\\ \\_\\ \\_____\\ \\_____\\ \\ \\_\\ \\ \\_____\\ \\_\\ \\_\\ \\_____\\
  \\/_____/\\/_/  \\/_/\\/_/\\/_/\\/_/\\/_/ \\/_/\\/_____/  \\/_/  \\/_/ /_/\\/_____/\\/_____/  \\/_/  \\/_____/\\/_/ /_/\\/_____/
""";
    private static final int STARTUP_ASCII_START_COLOR = 0xF59E0B;
    private static final int STARTUP_ASCII_END_COLOR = 0xF97316;
    private static final int BSTATS_PLUGIN_ID = 34642;

    private final StructureLifecycleCoordinator lifecycleCoordinator = new StructureLifecycleCoordinator();
    private final AtomicBoolean shutdownStarted = new AtomicBoolean(false);

    private StructureRuntimeComponents components;
    private boolean runtimeInitialized;
    private volatile boolean contentReady;
    private ServiceBackedStructureBridge bridge;
    private DebugCommand debugCommand;
    private MetricsRegistration metrics;

    public EmakiStructurePlugin() {
        super(AppConfig::defaults);
    }

    @Override
    public void onEnable() {
        ConsoleOutputs.sendGradientAscii(this, STARTUP_ASCII, STARTUP_ASCII_START_COLOR, STARTUP_ASCII_END_COLOR);
        LogTags.registerTags(this, StructureLogTag.values());
        shutdownStarted.set(false);
        components = lifecycleCoordinator.initialize(this);
        runtimeInitialized = true;
        setDebugLogger(EmakiCoreLibApi.createModuleDebugLogger(this, components.languageLoader()));
        debugLogger().setFallbackLoader(EmakiCoreLibApi.getService(LanguageAccess.class));
        debugCommand = new DebugCommand(debugLogger(), DEBUG_MODULES, getName());
        ConfigPrecheckLifecycleSupport.register(new StructureConfigPrecheckContributor(this));
        components.messageService().info(LogTag.STARTUP, "console.plugin_starting");
        components.bootstrapService().bootstrap();
        reloadContent();
        registerCommandHandler();
        registerListeners();
        installPublicApi();
        metrics = EmakiCoreLibApi.registerMetrics(this, BSTATS_PLUGIN_ID);
        components.messageService().info(LogTag.STARTUP, "console.plugin_started");
    }

    @Override
    public void onDisable() {
        if (!shutdownStarted.compareAndSet(false, true)) {
            return;
        }
        contentReady = false;
        ConfigPrecheckLifecycleSupport.unregister(StructureConfigPrecheckContributor.MODULE);
        if (bridge != null) {
            uninstallPublicApi();
        }
        if (!runtimeInitialized || components == null) {
            return;
        }
        components.generationScheduler().close();
        components.rollbackService().stop();
        components.rollbackService().drainBestEffort();
        components.spawnQueue().close();
        components.selectionManager().close();
        components.multiblockService().clearAll();
        HandlerList.unregisterAll(this);
        debugCommand = null;
        runtimeInitialized = false;
        components.messageService().info(LogTag.SHUTDOWN, "console.plugin_stopped");
    }

    @Override
    public YamlConfigLoader<AppConfig> appConfigLoader() {
        return components == null ? null : components.appConfigLoader();
    }

    public boolean contentReady() {
        return contentReady;
    }

    public boolean isShutdownStarted() {
        return shutdownStarted.get();
    }

    StructureRuntimeComponents components() {
        return components;
    }

    public MessageAccess messageService() {
        return components == null ? null : components.messageService();
    }

    public LanguageAccess languageLoader() {
        return components == null ? null : components.languageLoader();
    }

    public EmakiScheduling scheduling() {
        return components == null ? null : components.scheduling();
    }

    public DebugCommand debugCommand() {
        return debugCommand;
    }

    public TemplateRepository templateRepository() {
        return components == null ? null : components.templateRepository();
    }

    public SpawnSidecarRepository spawnSidecars() {
        return components == null ? null : components.spawnSidecars();
    }

    public FurnitureSidecarRepository furnitureSidecars() {
        return components == null ? null : components.furnitureSidecars();
    }

    public StructureTemplateCache templateCache() {
        return components == null ? null : components.templateCache();
    }

    public SelectionManager selectionManager() {
        return components == null ? null : components.selectionManager();
    }

    public GenerationService generationService() {
        return components == null ? null : components.generationService();
    }

    public StructureCommandRouter commandRouter() {
        return components == null ? null : components.commandRouter();
    }

    public MultiblockService multiblockService() {
        return components == null ? null : components.multiblockService();
    }

    public RollbackService rollbackService() {
        return components == null ? null : components.rollbackService();
    }

    public int reloadContent() {
        contentReady = false;
        int count = lifecycleCoordinator.reload(this);
        contentReady = true;
        return count;
    }

    private void registerCommandHandler() {
        registerCommand(ROOT_COMMAND, "EmakiStructure 命令",
                List.of("estru"),
                new StructureCommandAdapter(components.commandRouter(), "emakistructure.use"));
    }

    private void registerListeners() {
        getServer().getPluginManager().registerEvents(new SelectionQuitListener(this), this);
        getServer().getPluginManager().registerEvents(components.replaceListener(), this);
        MultiblockService service = components.multiblockService();
        getServer().getPluginManager().registerEvents(new BlockChangeDetectListener(this, service), this);
        getServer().getPluginManager().registerEvents(new MultiblockInteractListener(this, service), this);
        EmakiCoreLibApi.furnitureEventRelay()
                .subscribe(this, new StructureFurnitureEventSubscriber(service));
    }

    private void installPublicApi() {
        bridge = new ServiceBackedStructureBridge(this);
        EmakiStructureApi.install(bridge);
    }

    private void uninstallPublicApi() {
        EmakiStructureApi.uninstall(bridge);
        bridge = null;
    }
}
