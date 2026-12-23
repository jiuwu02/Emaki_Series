package emaki.jiuwu.craft.corelib;

import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceAccess;
import emaki.jiuwu.craft.corelib.api.CoreLibConfig;
import emaki.jiuwu.craft.corelib.api.debug.DebugLogger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import emaki.jiuwu.craft.corelib.api.action.pipeline.exec.StageDispatcher;
import emaki.jiuwu.craft.corelib.api.assembly.EmakiItemAssemblyService;
import emaki.jiuwu.craft.corelib.api.async.AsyncFileService;
import emaki.jiuwu.craft.corelib.api.async.AsyncTaskScheduler;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckService;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.dialog.DialogLoader;
import emaki.jiuwu.craft.corelib.api.dialog.DialogService;
import emaki.jiuwu.craft.corelib.api.display.DisplayRuntimeSettings;
import emaki.jiuwu.craft.corelib.display.DisplayServiceFactory;
import emaki.jiuwu.craft.corelib.api.display.ItemDisplayService;
import emaki.jiuwu.craft.corelib.api.display.TextDisplayService;
import emaki.jiuwu.craft.corelib.api.event.gameplay.GameplayEventPublisher;
import emaki.jiuwu.craft.corelib.api.gui.GuiBackend;
import emaki.jiuwu.craft.corelib.api.gui.GuiBackendRegistry;
import emaki.jiuwu.craft.corelib.api.gui.GuiClickThrottle;
import emaki.jiuwu.craft.corelib.api.gui.RegistryBackedGuiBackend;
import emaki.jiuwu.craft.corelib.api.item.ConfiguredItemService;
import emaki.jiuwu.craft.corelib.item.ItemSourceIntegrationCoordinator;
import emaki.jiuwu.craft.corelib.api.item.ItemSourceService;
import emaki.jiuwu.craft.corelib.api.loader.LanguageLoader;
import emaki.jiuwu.craft.corelib.metrics.BStatsService;
import emaki.jiuwu.craft.corelib.api.monitor.PerformanceMonitor;
import emaki.jiuwu.craft.corelib.api.runtime.AbstractLifecycleCoordinator;
import emaki.jiuwu.craft.corelib.api.runtime.CorePluginLifecycle;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.matcher.NameMatcherSupport;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.AsyncYamlFiles;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import java.util.logging.Level;

final class CoreLibLifecycleCoordinator
        extends AbstractLifecycleCoordinator<EmakiCoreLibPlugin, CoreLibRuntimeComponents> {

    private static final int ASYNC_FILE_WORKERS = 3;
    private static final String ASYNC_SCHEDULER_NAME = "emaki-corelib-async";
    private static final String FALLBACK_LANGUAGE = "zh_CN";

    @Override
    public CoreLibRuntimeComponents initialize(EmakiCoreLibPlugin plugin) {
        CoreLibConfig config = plugin.configModel() == null ? CoreLibConfig.defaults() : plugin.configModel();
        MiniMessages.configureDefaultNoItalic(config.miniMessageConfig().defaultNoItalic());
        NameMatcherSupport.installTranslations(plugin.vanillaTranslationService());
        ItemSourceService itemSourceService = (ItemSourceService) plugin.itemSourceService();
        LanguageLoader languageLoader =
                new LanguageLoader(plugin, "lang", "lang", config.language(), FALLBACK_LANGUAGE);
        MessageService messageService = new MessageService(plugin, languageLoader);
        LogTags.registerFallback(key -> {
            String value = messageService.message(key);
            return key.equals(value) ? null : value;
        });
        BStatsService bStatsService = new BStatsService(plugin, messageService);
        DebugLogger debugLogger = new DebugLogger(plugin, languageLoader);
        ItemSourceIntegrationCoordinator itemSourceIntegrationCoordinator =
                new ItemSourceIntegrationCoordinator(plugin, messageService, itemSourceService);
        ConfiguredItemService configuredItemService = new ConfiguredItemService(plugin, itemSourceService);
        ConfigPrecheckService configPrecheckService = new ConfigPrecheckService(messageService);

        StageDispatcher stageDispatcher =
                new StageDispatcher(EmakiCoreLibApi.scheduling(), plugin.platformCapabilities);
        PerformanceMonitor performanceMonitor = new PerformanceMonitor();
        AsyncTaskScheduler asyncTaskScheduler = AsyncTaskScheduler.forPlugin(
                ASYNC_SCHEDULER_NAME,
                performanceMonitor);
        AsyncFileService asyncFileService =
                new AsyncFileService(asyncTaskScheduler, ASYNC_FILE_WORKERS, performanceMonitor);
        AsyncYamlFiles asyncYamlFiles = new AsyncYamlFiles(asyncFileService);
        plugin.loadVanillaLanguageTableAsync(asyncTaskScheduler);
        CorePluginLifecycle corePluginLifecycle =
                new CorePluginLifecycle(plugin::finalizeCoreRuntimeAsync);
        corePluginLifecycle.start(asyncFileService, asyncTaskScheduler);
        languageLoader.load();
        GuiBackendRegistry guiBackendRegistry = new GuiBackendRegistry(
                messageService,
                plugin,
                EmakiCoreLibApi.scheduling(),
                plugin.threadOwnership());
        guiBackendRegistry.setConfiguredName(config.guiConfig().backend());
        GuiClickThrottle.configureIntervalMs(config.guiConfig().clickIntervalMs());
        GuiBackend guiBackend = new RegistryBackedGuiBackend(guiBackendRegistry, configuredItemService);
        EmakiItemAssemblyService itemAssemblyService = new EmakiItemAssemblyService(
                plugin.namespaceRegistry(),
                plugin.itemLayerCodecRegistry,
                itemSourceService,
                debugLogger,
                plugin.placeholderRegistry()
        );
        itemAssemblyService.configureAsync(
                asyncTaskScheduler, EmakiCoreLibApi.scheduling(), plugin, performanceMonitor);
        String displayBackend = config.displayConfig().resolveBackend(config.guiConfig().backend());
        DisplayRuntimeSettings displaySettings =
                DisplayRuntimeSettings.of(
                        config.displayConfig().viewDistanceBlocks(),
                        config.displayConfig().refreshIntervalTicks());
        TextDisplayService textDisplayService = DisplayServiceFactory.createTextService(
                plugin, displayBackend, displaySettings, EmakiCoreLibApi.scheduling());
        ItemDisplayService itemDisplayService = DisplayServiceFactory.createItemService(
                plugin, displayBackend, displaySettings, EmakiCoreLibApi.scheduling());
        debugLogger.log("display", (UUID) null, "common.display.backend_selected", Map.of(
                "requested_backend", displayBackend,
                "text_backend", textDisplayService.backendName(),
                "item_backend", itemDisplayService.backendName()
        ));
        releaseExampleDialogIfNeeded(plugin, config.dialogConfig().directory());
        DialogService dialogService = new DialogService(
                plugin,
                new DialogLoader(plugin, config.dialogConfig().directory()),
                itemSourceService,
                EmakiCoreLibApi.scheduling());
        dialogService.setEnabled(config.dialogConfig().enabled());
        dialogService.load();
        GameplayEventPublisher gameplayEventPublisher = new GameplayEventPublisher(
                plugin, EmakiCoreLibApi.scheduling(), plugin.eventBus(),
                () -> plugin.configModel() == null ? null : plugin.configModel().gameplayEventConfig(),
                plugin.mythicMobBridge());
        plugin.getServer().getPluginManager().registerEvents(gameplayEventPublisher, plugin);
        return new CoreLibRuntimeComponents(
                languageLoader,
                messageService,
                bStatsService,
                debugLogger,
                itemSourceIntegrationCoordinator,
                configuredItemService,
                configPrecheckService,
                stageDispatcher,
                performanceMonitor,
                asyncTaskScheduler,
                asyncFileService,
                asyncYamlFiles,
                corePluginLifecycle,
                guiBackendRegistry,
                guiBackend,
                itemAssemblyService,
                textDisplayService,
                itemDisplayService,
                dialogService,
                gameplayEventPublisher);
    }

    private static void releaseExampleDialogIfNeeded(EmakiCoreLibPlugin plugin, String directoryName) {
        Path dialogsDirectory = plugin.getDataFolder().toPath().resolve(directoryName);
        if (Files.isDirectory(dialogsDirectory)) {
            return;
        }
        for (String fileName : List.of("example_notice.yml", "example_shop.yml", "example_confirm.yml")) {
            try {
                YamlFiles.copyResourceIfMissing(plugin, "dialogs/" + fileName,
                        dialogsDirectory.resolve(fileName).toFile());
            } catch (Exception exception) {
                LogTags.send(plugin, LogTag.LOADER, Level.WARNING, "loader.release_example_dialog_failed", Map.of("file", fileName, "error", exception.getMessage()));
            }
        }
    }
}
