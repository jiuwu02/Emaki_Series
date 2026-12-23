package emaki.jiuwu.craft.gem;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import org.bukkit.Bukkit;
import org.bukkit.plugin.ServicePriority;

import emaki.jiuwu.craft.corelib.api.CoreLibHost;
import emaki.jiuwu.craft.corelib.api.action.pipeline.ActionLineRunner;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.chat.ChatInputService;
import emaki.jiuwu.craft.corelib.api.command.PaperCommandAdapter;
import emaki.jiuwu.craft.corelib.api.metrics.MetricsRegistration;
import emaki.jiuwu.craft.corelib.api.bootstrap.BootstrapAccess;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckLifecycleSupport;
import emaki.jiuwu.craft.corelib.api.debug.DebugCommand;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.editor.EditorHost;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader;
import emaki.jiuwu.craft.corelib.api.gui.GuiService;
import emaki.jiuwu.craft.gem.integration.GemAttributeBridge;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceAccess;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.plugin.AbstractConfigurableEmakiPlugin;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.text.ConsoleOutputs;
import emaki.jiuwu.craft.corelib.api.text.MessageAccessProvider;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.gem.action.GemStageRegistrar;
import emaki.jiuwu.craft.gem.api.EmakiGemApi;
import emaki.jiuwu.craft.gem.config.AppConfig;
import emaki.jiuwu.craft.gem.config.GemConfigPrecheckContributor;
import emaki.jiuwu.craft.gem.editor.GemEditorModule;
import emaki.jiuwu.craft.gem.integration.GemItemLayerPreviewLifecycle;
import emaki.jiuwu.craft.gem.integration.strengthen.GemStrengthenIntegration;
import emaki.jiuwu.craft.gem.listener.GemItemObtainListener;
import emaki.jiuwu.craft.gem.listener.GemPlayerLifecycleListener;
import emaki.jiuwu.craft.gem.loader.GemItemLoader;
import emaki.jiuwu.craft.gem.loader.GemLoader;
import emaki.jiuwu.craft.gem.loader.GemResonanceLoader;
import emaki.jiuwu.craft.gem.papi.GemPlaceholderExpansion;
import emaki.jiuwu.craft.gem.service.GemActionCoordinator;
import emaki.jiuwu.craft.gem.service.GemEconomyService;
import emaki.jiuwu.craft.gem.service.GemExtractService;
import emaki.jiuwu.craft.gem.service.GemGuiService;
import emaki.jiuwu.craft.gem.service.GemInlayService;
import emaki.jiuwu.craft.gem.service.GemItemFactory;
import emaki.jiuwu.craft.gem.service.GemItemMatcher;
import emaki.jiuwu.craft.gem.service.GemOperationJournal;
import emaki.jiuwu.craft.gem.service.GemPdcAttributeWriter;
import emaki.jiuwu.craft.gem.service.GemRerollSessionService;
import emaki.jiuwu.craft.gem.service.GemSnapshotBuilder;
import emaki.jiuwu.craft.gem.service.GemStateService;
import emaki.jiuwu.craft.gem.service.GemResonanceService;
import emaki.jiuwu.craft.gem.service.SocketOpenerService;
import emaki.jiuwu.craft.gem.apiimpl.DefaultEmakiGemApi;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.readiness.ModuleReadinessPhase;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import java.util.Map;
import java.util.logging.Level;

public class EmakiGemPlugin extends AbstractConfigurableEmakiPlugin<AppConfig> implements MessageAccessProvider {

    private static final String ROOT_COMMAND = "egem";

    private static final Set<String> DEBUG_MODULES = Set.of("inlay", "socket", "state", "gui", "pdc");

    private static final String STARTUP_ASCII = """
 ______  __    __  ______  __  __   __  ______  ______  __    __
/\\  ___\\/\\ "-./  \\/\\  __ \\/\\ \\/ /  /\\ \\/\\  ___\\/\\  ___\\/\\ "-./  \\
\\ \\  __\\\\ \\ \\-./\\ \\ \\  __ \\ \\  _"-.\\ \\ \\ \\ \\__ \\ \\  __\\\\ \\ \\-./\\ \\
 \\ \\_____\\ \\_\\ \\ \\_\\ \\_\\ \\_\\ \\_\\ \\_\\\\ \\_\\ \\_____\\ \\_____\\ \\_\\ \\ \\_\\
  \\/_____/\\/_/  \\/_/\\/_/\\/_/\\/_/\\/_/ \\/_/\\/_____/\\/_____/\\/_/  \\/_/
""";
    private static final int STARTUP_ASCII_START_COLOR = 0x22D3EE;
    private static final int STARTUP_ASCII_END_COLOR = 0xA855F7;
    private static final int BSTATS_PLUGIN_ID = 31767;

    private MetricsRegistration metrics;

    private final GemLifecycleCoordinator lifecycleCoordinator = new GemLifecycleCoordinator();
    private final GemItemLayerPreviewLifecycle itemLayerPreviewLifecycle = new GemItemLayerPreviewLifecycle(this);
    private final GemStrengthenIntegration strengthenIntegration = new GemStrengthenIntegration(this);
    private final GemCommandRouter commandRouter = new GemCommandRouter(this);

    private EmakiScheduling scheduling;
    private YamlConfigLoader<AppConfig> appConfigLoader;
    private LanguageAccess languageLoader;
    private GemLoader gemLoader;
    private GemItemLoader gemItemLoader;
    private GuiTemplateLoader guiTemplateLoader;
    private MessageAccess messageService;
    private BootstrapAccess bootstrapService;
    private GuiService guiService;
    private ItemSourceAccess coreItemSourceAccess;
    private GemAttributeBridge pdcAttributeGateway;
    private GemItemMatcher itemMatcher;
    private GemItemFactory itemFactory;
    private GemSnapshotBuilder snapshotBuilder;
    private GemStateService stateService;
    private GemEconomyService economyService;
    private GemRerollSessionService rerollSessionService;
    private GemActionCoordinator actionCoordinator;
    private SocketOpenerService socketOpenerService;
    private GemInlayService inlayService;
    private GemGuiService gemGuiService;
    private GemResonanceLoader resonanceLoader;
    private GemResonanceService resonanceService;
    private ChatInputService chatInputService;
    private GemEditorModule editorModule;
    private EditorHost editorService;
    private GemPlaceholderExpansion placeholderExpansion;
    private DebugCommand debugCommand;
    private GemStageRegistrar stageRegistrar;
    private final EmakiGemApi.Bridge gemApiBridge =
            new DefaultEmakiGemApi(this);
    private volatile boolean publicApiReady;

    public EmakiGemPlugin() {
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
        applyRuntimeComponents(lifecycleCoordinator.initialize(this));
        registerConfigPrecheckContributor();
        if (languageLoader != null) {
            languageLoader.load();
            languageLoader.setLanguage(appConfig().language());
        }
        messageService.info(LogTag.STARTUP, "console.plugin_starting");
        bootstrapService.bootstrap();
        reloadPluginState(false);
        registerCommandHandler();
        registerActions();
        registerEventHandlers();
        registerPublicApiService();
        itemLayerPreviewLifecycle.initialize();
        strengthenIntegration.initialize();
        ensurePlaceholderExpansion();
        metrics = EmakiCoreLibApi.registerMetrics(this, BSTATS_PLUGIN_ID);
        messageService.info(LogTag.STARTUP, "console.plugin_started");
    }

    @Override
    public void onDisable() {
        publicApiReady = false;
        if (rerollSessionService != null) {
            rerollSessionService.clearAll(GemRerollSessionService.TerminationReason.DISABLE);
        }
        GemOperationJournal.release(this);
        publishAbsent();
        ConfigPrecheckLifecycleSupport.unregister("gem");
        if (placeholderExpansion != null) {
            placeholderExpansion.unregister();
            placeholderExpansion = null;
        }
        itemLayerPreviewLifecycle.close();
        strengthenIntegration.close();
        if (stageRegistrar != null) {
            stageRegistrar.unregister();
            stageRegistrar = null;
        }
        EmakiGemApi.uninstall(gemApiBridge);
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
        getServer().getServicesManager().unregisterAll(this);
        lifecycleCoordinator.shutdown(this);
    }

    public void reloadPluginState(boolean closeOpenInventories) {
        if (editorService != null) {
            editorService.flushAll();
        }
        publicApiReady = false;
        publishLoading();
        lifecycleCoordinator.reload(this, closeOpenInventories);
        publicApiReady = true;
        publishReady();
    }

    public CompletableFuture<Void> reloadPluginStateAsync(boolean closeOpenInventories) {
        if (editorService != null) {
            editorService.flushAll();
        }
        publicApiReady = false;
        publishLoading();
        return lifecycleCoordinator.reloadAsync(this, closeOpenInventories, null)
                .thenRun(() -> {
                    publicApiReady = true;
                    publishReady();
                });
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



    private void registerConfigPrecheckContributor() {
        ConfigPrecheckLifecycleSupport.register(new GemConfigPrecheckContributor(this));
    }

    private void applyRuntimeComponents(GemRuntimeComponents components) {
        scheduling = components.scheduling();
        appConfigLoader = components.appConfigLoader();
        languageLoader = components.languageLoader();
        gemLoader = components.gemLoader();
        gemItemLoader = components.gemItemLoader();
        guiTemplateLoader = components.guiTemplateLoader();
        messageService = components.messageService();
        bootstrapService = components.bootstrapService();
        guiService = components.guiService();
        coreItemSourceAccess = components.coreItemSourceAccess();
        pdcAttributeGateway = components.pdcAttributeGateway();
        itemMatcher = components.itemMatcher();
        itemFactory = components.itemFactory();
        snapshotBuilder = components.snapshotBuilder();
        stateService = components.stateService();
        economyService = components.economyService();
        rerollSessionService = components.rerollSessionService();
        actionCoordinator = components.actionCoordinator();
        socketOpenerService = components.socketOpenerService();
        inlayService = components.inlayService();
        gemGuiService = components.gemGuiService();
        chatInputService = components.chatInputService();
        editorModule = components.editorModule();
        editorService = components.editorService();
        setDebugLogger(EmakiCoreLibApi.createModuleDebugLogger(this, languageLoader));
        debugLogger().setFallbackLoader(coreLib().languageLoader());
        debugCommand = new DebugCommand(debugLogger(), DEBUG_MODULES, getName());
        registerServices(components);
    }

    private void registerCommandHandler() {
        registerCommand(
                ROOT_COMMAND,
                "EmakiGem 命令",
                List.of("eg"),
                new PaperCommandAdapter(ROOT_COMMAND, "emakigem.use", commandRouter, commandRouter)
        );
    }

    private void registerActions() {
        stageRegistrar = new GemStageRegistrar(this);
        stageRegistrar.register();
    }

    private void registerEventHandlers() {
        if (guiService != null) {
            getServer().getPluginManager().registerEvents(guiService, this);
        }
        if (chatInputService != null) {
            getServer().getPluginManager().registerEvents(chatInputService, this);
        }
        getServer().getPluginManager().registerEvents(new GemItemObtainListener(this, scheduling), this);
        getServer().getPluginManager().registerEvents(new GemPlayerLifecycleListener(this), this);
    }

    private void registerPublicApiService() {
        EmakiGemApi.install(gemApiBridge);
    }

    public void ensurePlaceholderExpansion() {
        if (placeholderExpansion != null) {
            return;
        }
        if (!Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            return;
        }
        placeholderExpansion = new GemPlaceholderExpansion(this, stateService, gemItemLoader);
        placeholderExpansion.register();
        messageService.info(LogTag.INTEGRATION, "console.papi_registered");
    }

    public YamlConfigLoader<AppConfig> appConfigLoader() {
        return appConfigLoader;
    }

    public LanguageAccess languageLoader() {
        return languageLoader;
    }

    public GemLoader gemLoader() {
        return gemLoader;
    }

    public GemItemLoader gemItemLoader() {
        return gemItemLoader;
    }

    public GuiTemplateLoader guiTemplateLoader() {
        return guiTemplateLoader;
    }

    @Override
    public MessageAccess messageService() {
        return messageService;
    }

    public BootstrapAccess bootstrapService() {
        return bootstrapService;
    }

    public EmakiScheduling scheduling() {
        return scheduling;
    }

    public boolean publicApiReady() {
        return publicApiReady;
    }

    public GuiService guiService() {
        return guiService;
    }

    public CoreLibHost coreLib() {
        return EmakiCoreLibApi.requireService(CoreLibHost.class);
    }

    public ActionLineRunner actionLines() {
        return coreLib().actionLineRunner(this);
    }

    public ItemSourceAccess coreItemSourceAccess() {
        return coreItemSourceAccess;
    }

    public GemAttributeBridge pdcAttributeGateway() {
        return pdcAttributeGateway;
    }

    public GemItemMatcher itemMatcher() {
        return itemMatcher;
    }

    public GemItemFactory itemFactory() {
        return itemFactory;
    }

    public GemSnapshotBuilder snapshotBuilder() {
        return snapshotBuilder;
    }

    public GemStateService stateService() {
        return stateService;
    }

    public GemEconomyService economyService() {
        return economyService;
    }

    public GemRerollSessionService rerollSessionService() {
        return rerollSessionService;
    }

    public GemActionCoordinator actionCoordinator() {
        return actionCoordinator;
    }

    public SocketOpenerService socketOpenerService() {
        return socketOpenerService;
    }

    public GemInlayService inlayService() {
        return inlayService;
    }

    public GemGuiService gemGuiService() {
        return gemGuiService;
    }

    public GemStrengthenIntegration strengthenIntegration() {
        return strengthenIntegration;
    }

    public GemResonanceLoader resonanceLoader() {
        return resonanceLoader;
    }

    public GemResonanceService resonanceService() {
        return resonanceService;
    }

    public ChatInputService chatInputService() {
        return chatInputService;
    }

    public GemEditorModule editorModule() {
        return editorModule;
    }

    public EditorHost editorService() {
        return editorService;
    }

    public void setResonanceLoader(GemResonanceLoader resonanceLoader) {
        this.resonanceLoader = resonanceLoader;
    }

    public void setResonanceService(GemResonanceService resonanceService) {
        this.resonanceService = resonanceService;
    }

    public DebugCommand debugCommand() {
        return debugCommand;
    }
}
