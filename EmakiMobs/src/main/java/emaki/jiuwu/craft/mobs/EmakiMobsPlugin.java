package emaki.jiuwu.craft.mobs;

import emaki.jiuwu.craft.corelib.api.text.ConsoleOutputs;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckLifecycleSupport;
import emaki.jiuwu.craft.corelib.api.debug.DebugCommand;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.editor.EditorHost;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.gui.GuiService;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.metrics.MetricsRegistration;
import emaki.jiuwu.craft.corelib.api.plugin.AbstractConfigurableEmakiPlugin;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccessProvider;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.corelib.api.chat.ChatInputService;
import emaki.jiuwu.craft.mobs.api.EmakiMobsApi;
import emaki.jiuwu.craft.mobs.api.MobExtensions;
import emaki.jiuwu.craft.mobs.apiimpl.ServiceBackedMobsBridge;
import emaki.jiuwu.craft.mobs.command.MobsCommandAdapter;
import emaki.jiuwu.craft.mobs.command.MobsCommandRouter;
import emaki.jiuwu.craft.mobs.config.AppConfig;
import emaki.jiuwu.craft.mobs.config.MobsConfigPrecheckContributor;
import emaki.jiuwu.craft.mobs.editor.MobsEditorModule;
import emaki.jiuwu.craft.mobs.loader.MobDefinitionYamlLoader;
import emaki.jiuwu.craft.mobs.papi.MobsPlaceholderExpansion;
import emaki.jiuwu.craft.mobs.loader.MobSpec;
import emaki.jiuwu.craft.mobs.loader.SpawnRuleLoader;
import emaki.jiuwu.craft.mobs.loot.LootTableYamlLoader;
import emaki.jiuwu.craft.mobs.service.MobFactory;
import emaki.jiuwu.craft.mobs.service.MobIdentifier;
import emaki.jiuwu.craft.mobs.service.MobRefreshService;
import emaki.jiuwu.craft.mobs.selector.TargetSelectorLoader;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import org.bukkit.event.HandlerList;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.mobs.log.MobsLogTag;

public class EmakiMobsPlugin extends AbstractConfigurableEmakiPlugin<AppConfig> implements MessageAccessProvider {

    private static final String MODULE = "mobs";
    private static final String ROOT_COMMAND = "emobs";
    private static final Set<String> DEBUG_MODULES = Set.of(MODULE);

    private static final String STARTUP_ASCII = """
 ______  __    __  ______  __  __   __  __    __  ______  ______  ______
/\\  ___\\/\\ "-./  \\/\\  __ \\/\\ \\/ /  /\\ \\/\\ "-./  \\/\\  __ \\/\\  == \\/\\  ___\\
\\ \\  __\\\\ \\ \\-./\\ \\ \\  __ \\ \\  _"-.\\ \\ \\ \\ \\-./\\ \\ \\ \\/\\ \\ \\  __<\\ \\___  \\
 \\ \\_____\\ \\_\\ \\ \\_\\ \\_\\ \\_\\ \\_\\ \\_\\\\ \\_\\ \\_\\ \\ \\_\\ \\_____\\ \\_____\\/\\_____\\
  \\/_____/\\/_/  \\/_/\\/_/\\/_/\\/_/\\/_/ \\/_/\\/_/  \\/_/\\/_____/\\/_____/\\/_____/
""";
    private static final int STARTUP_ASCII_START_COLOR = 0x86EFAC;
    private static final int STARTUP_ASCII_END_COLOR = 0x34D399;
    private static final int BSTATS_PLUGIN_ID = 33427;

    private final MobsLifecycleCoordinator lifecycleCoordinator = new MobsLifecycleCoordinator();
    private final AtomicBoolean shutdownStarted = new AtomicBoolean(false);

    private MobsRuntimeComponents components;
    private boolean runtimeInitialized;
    private volatile boolean contentReady;
    private ServiceBackedMobsBridge bridge;
    private MobsPlaceholderExpansion placeholderExpansion;
    private DebugCommand debugCommand;
    private MetricsRegistration metrics;

    public EmakiMobsPlugin() {
        super(AppConfig::defaults);
    }

    @Override
    public void onEnable() {
        ConsoleOutputs.sendGradientAscii(this, STARTUP_ASCII, STARTUP_ASCII_START_COLOR, STARTUP_ASCII_END_COLOR);
        LogTags.registerTags(this, MobsLogTag.values());
        shutdownStarted.set(false);
        components = lifecycleCoordinator.initialize(this);
        runtimeInitialized = true;
        setDebugLogger(EmakiCoreLibApi.createModuleDebugLogger(this, components.languageLoader()));
        debugLogger().setFallbackLoader(EmakiCoreLibApi.getService(LanguageAccess.class));
        debugCommand = new DebugCommand(debugLogger(), DEBUG_MODULES, getName());
        ConfigPrecheckLifecycleSupport.register(new MobsConfigPrecheckContributor(this));
        components.messageService().info(LogTag.STARTUP, "console.plugin_starting");
        components.bootstrapService().bootstrap();
        reloadContent();
        lifecycleCoordinator.registerCustomActions(this);
        registerCommandHandler();
        registerListeners();
        installPublicApi();
        registerPlaceholderExpansion();
        metrics = EmakiCoreLibApi.registerMetrics(this, BSTATS_PLUGIN_ID);
        components.messageService().info(LogTag.STARTUP, "console.plugin_started");
    }

    @Override
    public void onDisable() {
        if (!shutdownStarted.compareAndSet(false, true)) {
            return;
        }
        contentReady = false;
        ConfigPrecheckLifecycleSupport.unregister(MobsConfigPrecheckContributor.MODULE);
        unregisterPlaceholderExpansion();
        if (bridge != null) {
            uninstallPublicApi();
        }
        if (!runtimeInitialized || components == null) {
            return;
        }
        components.editorService().closeAll();
        components.chatInputService().close();
        components.guiService().closeAll();
        lifecycleCoordinator.unregisterCustomActions();
        HandlerList.unregisterAll(this);
        components.mobModelManager().close();
        components.mobAttributeRegistrar().unregister();
        components.scoreSnapshotService().close();
        components.threatTableManager().close();
        components.bossBarManager().close();
        components.mobExtensions().close();
        components.mobIdentifier().clearTracked();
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

    MobsRuntimeComponents components() {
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

    public MobFactory mobFactory() {
        return components == null ? null : components.mobFactory();
    }

    public MobIdentifier mobIdentifier() {
        return components == null ? null : components.mobIdentifier();
    }

    public MobRefreshService mobRefreshService() {
        return components == null ? null : components.mobRefreshService();
    }

    public MobExtensions mobExtensions() {
        return components == null ? null : components.mobExtensions();
    }

    public AtomicReference<Map<String, MobSpec>> mobRegistry() {
        return components == null ? null : components.mobRegistry();
    }

    public MobDefinitionYamlLoader mobDefinitionLoader() {
        return components == null ? null : components.mobDefinitionLoader();
    }

    public TargetSelectorLoader targetSelectorLoader() {
        return components == null ? null : components.targetSelectorLoader();
    }

    public LootTableYamlLoader lootTableLoader() {
        return components == null ? null : components.lootTableLoader();
    }

    public SpawnRuleLoader spawnRuleLoader() {
        return components == null ? null : components.spawnRuleLoader();
    }

    public GuiService guiService() {
        return components == null ? null : components.guiService();
    }

    public GuiTemplateLoader guiTemplateLoader() {
        return components == null ? null : components.guiTemplateLoader();
    }

    public ChatInputService chatInputService() {
        return components == null ? null : components.chatInputService();
    }

    public MobsEditorModule editorModule() {
        return components == null ? null : components.editorModule();
    }

    public EditorHost editorService() {
        return components == null ? null : components.editorService();
    }

    public int reloadContent() {
        if (components != null && components.editorService() != null) {
            components.editorService().flushAll();
        }
        contentReady = false;
        int count = lifecycleCoordinator.reload(this);
        contentReady = true;
        return count;
    }

    private void registerCommandHandler() {
        var commandRouter = new MobsCommandRouter(this);
        registerCommand(ROOT_COMMAND, "EmakiMobs 命令",
                List.of("em"),
                new MobsCommandAdapter(commandRouter, "emakimobs.use"));
    }

    private void registerListeners() {
        getServer().getPluginManager().registerEvents(components.guiService(), this);
        getServer().getPluginManager().registerEvents(components.chatInputService(), this);
        getServer().getPluginManager().registerEvents(components.mobIdentifier(), this);
        getServer().getPluginManager().registerEvents(components.mobDropHandler(), this);
        getServer().getPluginManager().registerEvents(components.naturalSpawnHandler(), this);
        getServer().getPluginManager().registerEvents(components.mobTriggerListener(), this);
        getServer().getPluginManager().registerEvents(components.typeOverrideApplicator(), this);
        getServer().getPluginManager().registerEvents(components.scoreSnapshotService(), this);
        getServer().getPluginManager().registerEvents(components.threatTableManager(), this);
        getServer().getPluginManager().registerEvents(components.bossBarManager(), this);
        getServer().getPluginManager().registerEvents(components.mobModelManager(), this);
        getServer().getPluginManager().registerEvents(components.mobExtensions(), this);
    }

    private void registerPlaceholderExpansion() {
        if (placeholderExpansion != null || !getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            return;
        }
        placeholderExpansion = new MobsPlaceholderExpansion(this);
        placeholderExpansion.register();
        getServer().getPluginManager().registerEvents(placeholderExpansion, this);
        components.messageService().info(LogTag.INTEGRATION, "integration.papi_registered");
    }

    private void unregisterPlaceholderExpansion() {
        if (placeholderExpansion == null) {
            return;
        }
        placeholderExpansion.clearCaches();
        placeholderExpansion.unregister();
        placeholderExpansion = null;
    }

    private void installPublicApi() {
        bridge = new ServiceBackedMobsBridge(this);
        EmakiMobsApi.install(bridge);
    }

    private void uninstallPublicApi() {
        EmakiMobsApi.uninstall(bridge);
        bridge = null;
    }
}
