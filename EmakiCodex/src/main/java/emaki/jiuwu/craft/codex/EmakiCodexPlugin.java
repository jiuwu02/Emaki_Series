package emaki.jiuwu.craft.codex;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import emaki.jiuwu.craft.codex.action.CodexStageRegistrar;
import emaki.jiuwu.craft.codex.advancement.AdvancementJsonBuilder;
import emaki.jiuwu.craft.codex.advancement.AdvancementListener;
import emaki.jiuwu.craft.codex.advancement.AdvancementPlatform;
import emaki.jiuwu.craft.codex.advancement.AdvancementRegistrar;
import emaki.jiuwu.craft.codex.advancement.AdvancementService;
import emaki.jiuwu.craft.codex.advancement.loader.AdvancementPageLoader;
import emaki.jiuwu.craft.codex.advancement.packet.AdvancementPacketGateway;
import emaki.jiuwu.craft.codex.advancement.trigger.AdvancementTriggerRegistry;
import emaki.jiuwu.craft.codex.advancement.trigger.CodexGameplaySubscriber;
import emaki.jiuwu.craft.codex.advancement.trigger.CodexTriggerService;
import emaki.jiuwu.craft.codex.codex.gui.CodexGuiService;
import emaki.jiuwu.craft.codex.codex.loader.CodexCategoryLoader;
import emaki.jiuwu.craft.codex.codex.provider.CodexProviderRegistrar;
import emaki.jiuwu.craft.codex.codex.service.CodexEntryService;
import emaki.jiuwu.craft.codex.codex.service.PlayerCodexStore;
import emaki.jiuwu.craft.codex.config.AppConfig;
import emaki.jiuwu.craft.codex.config.CodexConfigPrecheckContributor;
import emaki.jiuwu.craft.codex.editor.CodexEditorModule;
import emaki.jiuwu.craft.codex.api.EmakiCodexApi;
import emaki.jiuwu.craft.codex.listener.PlayerConnectionListener;
import emaki.jiuwu.craft.codex.papi.CodexPlaceholderExpansion;
import emaki.jiuwu.craft.codex.script.TriggerScriptBridge;
import emaki.jiuwu.craft.corelib.api.CoreLibHost;
import emaki.jiuwu.craft.corelib.api.action.pipeline.ActionLineRunner;
import emaki.jiuwu.craft.corelib.api.chat.ChatInputService;
import emaki.jiuwu.craft.corelib.api.command.PaperCommandAdapter;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckLifecycleSupport;
import emaki.jiuwu.craft.corelib.api.debug.DebugCommand;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.editor.EditorHost;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.execution.ThreadOwnership;
import emaki.jiuwu.craft.corelib.api.gui.GuiService;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader;
import emaki.jiuwu.craft.corelib.api.metrics.MetricsRegistration;
import emaki.jiuwu.craft.corelib.api.plugin.AbstractConfigurableEmakiPlugin;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.text.ConsoleOutputs;
import emaki.jiuwu.craft.corelib.api.text.MessageAccessProvider;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.codex.apiimpl.DefaultEmakiCodexApi;
import emaki.jiuwu.craft.corelib.api.bootstrap.BootstrapAccess;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.readiness.ModuleReadinessPhase;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.codex.log.CodexLogTag;
import java.util.Map;
import java.util.logging.Level;

public class EmakiCodexPlugin extends AbstractConfigurableEmakiPlugin<AppConfig>
        implements MessageAccessProvider {

    private static final String ROOT_COMMAND = "ecodex";
    private static final Set<String> DEBUG_MODULES = Set.of("advancement");
    private static final int BSTATS_PLUGIN_ID = 32376;

    private static final String STARTUP_ASCII = """
 ______  __    __  ______  __  __   __  ______  ______  _____   ______  __  __
/\\  ___\\/\\ "-./  \\/\\  __ \\/\\ \\/ /  /\\ \\/\\  ___\\/\\  __ \\/\\  __-./\\  ___\\/\\_\\_\\_\\
\\ \\  __\\\\ \\ \\-./\\ \\ \\  __ \\ \\  _"-.\\ \\ \\ \\ \\___\\ \\ \\/\\ \\ \\ \\/\\ \\ \\  __\\\\/_/\\_\\/_
 \\ \\_____\\ \\_\\ \\ \\_\\ \\_\\ \\_\\ \\_\\ \\_\\\\ \\_\\ \\_____\\ \\_____\\ \\____-\\ \\_____\\/\\_\\/\\_\\
  \\/_____/\\/_/  \\/_/\\/_/\\/_/\\/_/\\/_/ \\/_/\\/_____/\\/_____/\\/____/ \\/_____/\\/_/\\/_/
""";
    private static final int STARTUP_ASCII_START_COLOR = 0xD946EF;
    private static final int STARTUP_ASCII_END_COLOR = 0xF59E0B;

    private final CodexLifecycleCoordinator lifecycleCoordinator = new CodexLifecycleCoordinator();
    private final CodexCommandRouter commandRouter = new CodexCommandRouter(this);

    private YamlConfigLoader<AppConfig> appConfigLoader;
    private MessageAccess messageService;
    private LanguageAccess languageLoader;
    private BootstrapAccess bootstrapService;
    private AdvancementPageLoader advancementPageLoader;
    private AdvancementPlatform advancementPlatform;
    private AdvancementJsonBuilder advancementJsonBuilder;
    private AdvancementRegistrar advancementRegistrar;
    private AdvancementService advancementService;
    private AdvancementPacketGateway advancementPacketGateway;
    private AdvancementTriggerRegistry advancementTriggerRegistry;
    private CodexTriggerService triggerService;
    private EmakiScheduling scheduling;
    private ThreadOwnership threadOwnership;
    private GuiService guiService;
    private GuiTemplateLoader guiTemplateLoader;
    private CodexCategoryLoader codexCategoryLoader;
    private PlayerCodexStore codexStore;
    private CodexProviderRegistrar codexProviderRegistrar;
    private CodexEntryService codexEntryService;
    private CodexGuiService codexGuiService;
    private ChatInputService chatInputService;
    private CodexEditorModule editorModule;
    private EditorHost editorService;
    private TriggerScriptBridge scriptBridge;

    private AdvancementListener advancementListener;
    private CodexGameplaySubscriber gameplaySubscriber;
    private PlayerConnectionListener connectionListener;
    private DebugCommand debugCommand;
    private CodexStageRegistrar stageRegistrar;
    private CodexPlaceholderExpansion placeholderExpansion;
    private MetricsRegistration metrics;

    private volatile boolean contentReady;

    private final EmakiCodexApi.Bridge apiBridge =
            new DefaultEmakiCodexApi(this);

    public EmakiCodexPlugin() {
        super(AppConfig::defaults);
    }

    @Override
    public void onEnable() {
        ConsoleOutputs.sendGradientAscii(
                this,
                STARTUP_ASCII,
                STARTUP_ASCII_START_COLOR,
                STARTUP_ASCII_END_COLOR
        );
        LogTags.registerTags(this, CodexLogTag.values());
        applyRuntimeComponents(lifecycleCoordinator.initialize(this));
        messageService.info(LogTag.STARTUP, "console.plugin_starting");
        bootstrapService.bootstrap();
        registerActions();

        registerConfigPrecheckContributor();
        reloadPluginState();
        registerCommandHandler();
        registerEventHandlers();
        EmakiCodexApi.install(apiBridge);
        registerPlaceholderExpansion();
        metrics = EmakiCoreLibApi.registerMetrics(this, BSTATS_PLUGIN_ID);
        messageService.info(LogTag.STARTUP, "console.plugin_started");
    }

    @Override
    public void onDisable() {
        contentReady = false;
        publishAbsent();
        ConfigPrecheckLifecycleSupport.unregister("codex");
        EmakiCodexApi.uninstall(apiBridge);
        unregisterPlaceholderExpansion();
        if (gameplaySubscriber != null) {
            gameplaySubscriber.unsubscribe();
            gameplaySubscriber = null;
        }
        if (metrics != null) {
            metrics.close();
            metrics = null;
        }
        if (editorService != null) {
            editorService.closeAll();
        }
        if (chatInputService != null) {
            chatInputService.close();
        }
        lifecycleCoordinator.shutdown(this);
    }

    public void reloadPluginState() {
        if (editorService != null) {
            editorService.flushAll();
        }
        contentReady = false;
        publishLoading();
        lifecycleCoordinator.reload(this);
        contentReady = true;
        publishReady();
    }

    public boolean contentReady() {
        return contentReady;
    }

    private void publishReady() {
        EmakiCoreLibApi.publishModuleReadiness(getName(), ModuleReadinessPhase.READY);
    }

    private void publishLoading() {
        EmakiCoreLibApi.publishModuleReadiness(getName(), ModuleReadinessPhase.LOADING);
    }

    private void publishAbsent() {
        EmakiCoreLibApi.publishModuleReadiness(getName(), ModuleReadinessPhase.ABSENT);
    }

    private void registerPlaceholderExpansion() {
        if (placeholderExpansion != null || !getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            return;
        }
        placeholderExpansion = new CodexPlaceholderExpansion(this);
        placeholderExpansion.register();
        messageService.info(LogTag.INTEGRATION, "console.papi_registered");
    }

    private void unregisterPlaceholderExpansion() {
        if (placeholderExpansion == null) {
            return;
        }
        placeholderExpansion.unregister();
        placeholderExpansion = null;
    }

    private void registerConfigPrecheckContributor() {
        ConfigPrecheckLifecycleSupport.register(new CodexConfigPrecheckContributor(this));
    }

    private void applyRuntimeComponents(CodexRuntimeComponents components) {
        appConfigLoader = components.appConfigLoader();
        languageLoader = components.languageLoader();
        messageService = components.messageService();
        bootstrapService = components.bootstrapService();
        advancementPageLoader = components.advancementPageLoader();
        advancementPlatform = components.advancementPlatform();
        advancementJsonBuilder = components.advancementJsonBuilder();
        advancementRegistrar = components.advancementRegistrar();
        advancementService = components.advancementService();
        advancementPacketGateway = components.advancementPacketGateway();
        advancementTriggerRegistry = components.advancementTriggerRegistry();
        triggerService = components.triggerService();
        scheduling = components.scheduling();
        threadOwnership = components.threadOwnership();
        guiService = components.guiService();
        guiTemplateLoader = components.guiTemplateLoader();
        codexCategoryLoader = components.codexCategoryLoader();
        codexStore = components.codexStore();
        codexProviderRegistrar = components.codexProviderRegistrar();
        codexEntryService = components.codexEntryService();
        codexGuiService = components.codexGuiService();
        chatInputService = components.chatInputService();
        editorModule = components.editorModule();
        editorService = components.editorService();

        setDebugLogger(EmakiCoreLibApi.createModuleDebugLogger(this, languageLoader));
        debugLogger().setFallbackLoader(coreLib().languageLoader());
        debugCommand = new DebugCommand(debugLogger(), DEBUG_MODULES, getName());
        registerServices(components);
        scriptBridge = new TriggerScriptBridge(this);
    }

    private void registerActions() {
        stageRegistrar = new CodexStageRegistrar(this, coreLib().itemSourceService());
        stageRegistrar.register();
    }

    public CodexStageRegistrar stageRegistrar() {
        return stageRegistrar;
    }

    private void registerCommandHandler() {
        registerCommand(
                ROOT_COMMAND,
                "EmakiCodex 命令",
                List.of("ecx"),
                new PaperCommandAdapter(ROOT_COMMAND, "emakicodex.use", commandRouter, commandRouter)
        );
    }

    private void registerEventHandlers() {
        if (guiService != null) {
            getServer().getPluginManager().registerEvents(guiService, this);
        }
        if (chatInputService != null) {
            getServer().getPluginManager().registerEvents(chatInputService, this);
        }
        getServer().getPluginManager().registerEvents(advancementRegistrar, this);
        getServer().getPluginManager().registerEvents(advancementTriggerRegistry, this);
        advancementListener = new AdvancementListener(this, advancementRegistrar);
        getServer().getPluginManager().registerEvents(advancementListener, this);
        gameplaySubscriber = new CodexGameplaySubscriber(this, triggerService);
        gameplaySubscriber.subscribe(coreLib().eventBus());
        connectionListener = new PlayerConnectionListener(this);
        getServer().getPluginManager().registerEvents(connectionListener, this);
        registerAdvancementPacketChannel();
    }

    private void registerAdvancementPacketChannel() {
        if (!appConfig().packetCoordinates()) {
            return;
        }
        if (advancementPacketGateway.register()) {
            messageService.info(CodexLogTag.PACKET, "console.advancement_packet_enabled");
        } else {
            messageService.info(CodexLogTag.PACKET, "console.advancement_packet_absent");
        }
    }

    @Override
    public YamlConfigLoader<AppConfig> appConfigLoader() {
        return appConfigLoader;
    }

    @Override
    public MessageAccess messageService() {
        return messageService;
    }

    public LanguageAccess languageLoader() {
        return languageLoader;
    }

    public BootstrapAccess bootstrapService() {
        return bootstrapService;
    }

    public CoreLibHost coreLib() {
        return EmakiCoreLibApi.requireService(CoreLibHost.class);
    }

    public ActionLineRunner actionLines() {
        return coreLib().actionLineRunner(this);
    }

    public AdvancementPageLoader advancementPageLoader() {
        return advancementPageLoader;
    }

    public AdvancementRegistrar advancementRegistrar() {
        return advancementRegistrar;
    }

    public AdvancementService advancementService() {
        return advancementService;
    }

    public AdvancementPacketGateway advancementPacketGateway() {
        return advancementPacketGateway;
    }

    public AdvancementTriggerRegistry advancementTriggerRegistry() {
        return advancementTriggerRegistry;
    }

    public DebugCommand debugCommand() {
        return debugCommand;
    }

    public EmakiScheduling scheduling() {
        return scheduling;
    }

    public ThreadOwnership threadOwnership() {
        return threadOwnership;
    }

    public GuiService guiService() {
        return guiService;
    }

    public GuiTemplateLoader guiTemplateLoader() {
        return guiTemplateLoader;
    }

    public CodexCategoryLoader codexCategoryLoader() {
        return codexCategoryLoader;
    }

    public PlayerCodexStore codexStore() {
        return codexStore;
    }

    public CodexProviderRegistrar codexProviderRegistrar() {
        return codexProviderRegistrar;
    }

    public CodexEntryService codexEntryService() {
        return codexEntryService;
    }

    public CodexGuiService codexGuiService() {
        return codexGuiService;
    }

    public ChatInputService chatInputService() {
        return chatInputService;
    }

    public CodexEditorModule editorModule() {
        return editorModule;
    }

    public EditorHost editorService() {
        return editorService;
    }

    public TriggerScriptBridge scriptBridge() {
        return scriptBridge;
    }
}
