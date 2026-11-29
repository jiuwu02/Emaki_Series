package emaki.jiuwu.craft.cooking;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import emaki.jiuwu.craft.corelib.EmakiCoreLibPlugin;
import emaki.jiuwu.craft.corelib.async.AsyncTaskScheduler;
import emaki.jiuwu.craft.corelib.api.assembly.EmakiNamespaceDefinition;
import emaki.jiuwu.craft.corelib.api.async.AsyncFailures;
import emaki.jiuwu.craft.corelib.api.data.PlayerDataLease;
import emaki.jiuwu.craft.corelib.api.data.PlayerDomainRepository;
import emaki.jiuwu.craft.corelib.bootstrap.BootstrapService;
import emaki.jiuwu.craft.corelib.chat.ChatInputService;
import emaki.jiuwu.craft.corelib.config.precheck.ConfigPrecheckReport;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.editor.EditorService;
import emaki.jiuwu.craft.corelib.execution.ExecutionDispatcher;
import emaki.jiuwu.craft.corelib.execution.ThreadOwnership;
import emaki.jiuwu.craft.corelib.api.integration.CraftEngineBlockBridge;
import emaki.jiuwu.craft.corelib.api.integration.CustomBlockBridge;
import emaki.jiuwu.craft.corelib.gui.GuiService;
import emaki.jiuwu.craft.corelib.gui.GuiTemplateLoader;
import emaki.jiuwu.craft.corelib.loader.LanguageLoader;
import emaki.jiuwu.craft.corelib.runtime.AbstractLifecycleCoordinator;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.corelib.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.cooking.config.AppConfig;
import emaki.jiuwu.craft.cooking.editor.CookingEditorModule;
import emaki.jiuwu.craft.cooking.loader.ChoppingBoardRecipeLoader;
import emaki.jiuwu.craft.cooking.loader.FermentationBarrelRecipeLoader;
import emaki.jiuwu.craft.cooking.loader.GrinderRecipeLoader;
import emaki.jiuwu.craft.cooking.loader.JuicerRecipeLoader;
import emaki.jiuwu.craft.cooking.loader.NutritionTypeLoader;
import emaki.jiuwu.craft.cooking.loader.OvenRecipeLoader;
import emaki.jiuwu.craft.cooking.loader.SteamerRecipeLoader;
import emaki.jiuwu.craft.cooking.loader.WokRecipeLoader;
import emaki.jiuwu.craft.cooking.service.ChoppingBoardRuntimeService;
import emaki.jiuwu.craft.cooking.service.CookingBlockMatcher;
import emaki.jiuwu.craft.cooking.service.CookingCompletionCoordinator;
import emaki.jiuwu.craft.cooking.service.CookingInspectService;
import emaki.jiuwu.craft.cooking.service.CookingRecipeService;
import emaki.jiuwu.craft.cooking.service.CookingRewardService;
import emaki.jiuwu.craft.cooking.service.CookingSettingsService;
import emaki.jiuwu.craft.cooking.service.FermentationBarrelRuntimeService;
import emaki.jiuwu.craft.cooking.service.GrinderRuntimeService;
import emaki.jiuwu.craft.cooking.service.JuicerRuntimeService;
import emaki.jiuwu.craft.cooking.service.NutritionService;
import emaki.jiuwu.craft.cooking.service.NutritionTypeRegistry;
import emaki.jiuwu.craft.cooking.service.OvenRuntimeService;
import emaki.jiuwu.craft.cooking.service.PlayerNutritionDataStore;
import emaki.jiuwu.craft.cooking.service.StationStateStore;
import emaki.jiuwu.craft.cooking.service.SteamerRuntimeService;
import emaki.jiuwu.craft.cooking.service.WokRuntimeService;
import emaki.jiuwu.craft.cooking.service.display.CookingDisplayService;
import emaki.jiuwu.craft.cooking.service.display.CookingDisplayServiceFactory;
import emaki.jiuwu.craft.cooking.service.display.CookingTextDisplayService;
import emaki.jiuwu.craft.cooking.service.display.CookingTextDisplayServiceFactory;
import emaki.jiuwu.craft.corelib.log.LogTags;
import emaki.jiuwu.craft.corelib.log.LogTag;
import java.util.logging.Level;

final class CookingLifecycleCoordinator extends AbstractLifecycleCoordinator<EmakiCookingPlugin, CookingRuntimeComponents> {

    private static final String DEFAULT_PREFIX = "<gray>[ <gradient:#22C55E:#FACC15>EmakiCooking</gradient> ]</gray>";
    private static final List<String> VERSIONED_FILES = List.of("lang/zh_CN.yml", "lang/en_US.yml");
    private static final List<String> EXTRA_DIRECTORIES = List.of(
            "recipes/chopping_board",
            "recipes/wok",
            "recipes/grinder",
            "recipes/steamer",
            "recipes/oven",
            "recipes/juicer",
            "recipes/fermentation_barrel",
            "item_adjustments",
            "data/stations",
            "data/stations/index",
            "data/stations-legacy-backup",
            "nutrition",
            "data/nutrition",
            "data/completions"
    );

    @Override
    public CookingRuntimeComponents initialize(EmakiCookingPlugin plugin) {
        EmakiCoreLibPlugin coreLibPlugin = EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class);
        EmakiScheduling taskScheduler = EmakiCoreLibApi.scheduling();
        ExecutionDispatcher executionDispatcher = EmakiCoreLibApi.requireService(ExecutionDispatcher.class);
        ThreadOwnership threadOwnership = EmakiCoreLibApi.requireService(ThreadOwnership.class);
        registerAssemblyLayer(coreLibPlugin);
        YamlConfigLoader<AppConfig> appConfigLoader = new YamlConfigLoader<>(
                plugin,
                "config.yml", "config.yml",
                AppConfig::defaults,
                this::parseAppConfig,
                "console.loader_config_load_error", "version");
        appConfigLoader.load();
        LanguageLoader languageLoader = moduleLanguageLoader(plugin);
        languageLoader.load();
        ChoppingBoardRecipeLoader choppingBoardRecipeLoader = new ChoppingBoardRecipeLoader(plugin);
        WokRecipeLoader wokRecipeLoader = new WokRecipeLoader(plugin);
        GrinderRecipeLoader grinderRecipeLoader = new GrinderRecipeLoader(plugin);
        SteamerRecipeLoader steamerRecipeLoader = new SteamerRecipeLoader(plugin);
        OvenRecipeLoader ovenRecipeLoader = new OvenRecipeLoader(plugin);
        JuicerRecipeLoader juicerRecipeLoader = new JuicerRecipeLoader(plugin);
        FermentationBarrelRecipeLoader fermentationBarrelRecipeLoader = new FermentationBarrelRecipeLoader(plugin);
        MessageService messageService = new MessageService(plugin, languageLoader, DEFAULT_PREFIX, true);
        BootstrapService bootstrapService = new BootstrapService(
                plugin,
                messageService,
                VERSIONED_FILES,
                staticFiles(plugin),
                defaultDataFiles(plugin),
                EXTRA_DIRECTORIES,
                bootstrapHooks(releaseDefaultData(appConfigLoader, AppConfig::releaseDefaultData), null, null)
        );
        CraftEngineBlockBridge craftEngineBlockBridge = coreLibPlugin.craftEngineBlockBridge();
        CustomBlockBridge itemsAdderBlockBridge = coreLibPlugin.itemsAdderBlockBridge();
        CustomBlockBridge nexoBlockBridge = coreLibPlugin.nexoBlockBridge();
        CustomBlockBridge oraxenBlockBridge = coreLibPlugin.oraxenBlockBridge();
        CookingSettingsService settingsService = new CookingSettingsService(plugin);
        settingsService.reload();
        CookingBlockMatcher blockMatcher = new CookingBlockMatcher(settingsService, craftEngineBlockBridge, itemsAdderBlockBridge, nexoBlockBridge, oraxenBlockBridge);
        var cookingFileScope = coreLibPlugin.asyncFileScope(plugin);
        StationStateStore stationStateStore = new StationStateStore(
                plugin, cookingFileScope, taskScheduler, threadOwnership);
        CookingRecipeService recipeService = new CookingRecipeService(plugin, settingsService);
        CookingRewardService rewardService = new CookingRewardService(
                plugin,
                messageService,
                coreLibPlugin.itemSourceService(),
                plugin.actionLines(),
                coreLibPlugin.itemAssemblyService(),
                taskScheduler,
                threadOwnership
        );
        rewardService.setRecipeService(recipeService);
        CookingCompletionCoordinator completionCoordinator = new CookingCompletionCoordinator(
                plugin, rewardService, cookingFileScope, taskScheduler);
        CookingInspectService inspectService = new CookingInspectService(messageService, coreLibPlugin.itemSourceService(), stationStateStore, blockMatcher, settingsService);
        CookingDisplayService displayService = CookingDisplayServiceFactory.create(
                plugin, settingsService, executionDispatcher);
        CookingTextDisplayService textDisplayService = CookingTextDisplayServiceFactory.create(
                plugin, settingsService, executionDispatcher);
        ChoppingBoardRuntimeService choppingBoardRuntimeService = new ChoppingBoardRuntimeService(
                plugin,
                messageService,
                settingsService,
                blockMatcher,
                stationStateStore,
                recipeService,
                coreLibPlugin.itemSourceService(),
                displayService,
                textDisplayService
        );
        WokRuntimeService wokRuntimeService = new WokRuntimeService(
                plugin,
                messageService,
                settingsService,
                blockMatcher,
                stationStateStore,
                recipeService,
                rewardService,
                coreLibPlugin.itemSourceService(),
                displayService,
                textDisplayService
        );
        GrinderRuntimeService grinderRuntimeService = new GrinderRuntimeService(
                plugin,
                messageService,
                settingsService,
                blockMatcher,
                stationStateStore,
                recipeService,
                coreLibPlugin.itemSourceService(),
                textDisplayService,
                taskScheduler
        );
        SteamerRuntimeService steamerRuntimeService = new SteamerRuntimeService(
                plugin,
                messageService,
                settingsService,
                blockMatcher,
                stationStateStore,
                recipeService,
                rewardService,
                coreLibPlugin.itemSourceService(),
                textDisplayService,
                taskScheduler
        );
        OvenRuntimeService ovenRuntimeService = new OvenRuntimeService(
                plugin,
                messageService,
                settingsService,
                blockMatcher,
                stationStateStore,
                recipeService,
                rewardService,
                coreLibPlugin.itemSourceService(),
                textDisplayService,
                taskScheduler
        );
        JuicerRuntimeService juicerRuntimeService = new JuicerRuntimeService(
                plugin,
                messageService,
                settingsService,
                blockMatcher,
                stationStateStore,
                recipeService,
                rewardService,
                coreLibPlugin.itemSourceService(),
                textDisplayService
        );
        FermentationBarrelRuntimeService fermentationBarrelRuntimeService = new FermentationBarrelRuntimeService(
                plugin,
                messageService,
                settingsService,
                blockMatcher,
                stationStateStore,
                recipeService,
                completionCoordinator,
                coreLibPlugin.itemSourceService(),
                textDisplayService,
                taskScheduler
        );
        choppingBoardRuntimeService.setCompletionCoordinator(completionCoordinator);
        wokRuntimeService.setCompletionCoordinator(completionCoordinator);
        grinderRuntimeService.setCompletionCoordinator(completionCoordinator);
        steamerRuntimeService.setCompletionCoordinator(completionCoordinator);
        ovenRuntimeService.setCompletionCoordinator(completionCoordinator);
        juicerRuntimeService.setCompletionCoordinator(completionCoordinator);
        NutritionTypeLoader nutritionTypeLoader = new NutritionTypeLoader(plugin);
        nutritionTypeLoader.load();
        NutritionTypeRegistry nutritionTypeRegistry = new NutritionTypeRegistry();
        nutritionTypeRegistry.reload(nutritionTypeLoader.types());
        var nutritionDataFiles = coreLibPlugin.asyncYamlFiles(plugin);
        PlayerNutritionDataStore nutritionDataStore = new PlayerNutritionDataStore(plugin, () -> nutritionDataFiles);
        if (appConfigLoader.current().databaseBackend()) {
            PlayerDomainRepository repository = coreLibPlugin.getService(PlayerDomainRepository.class);
            PlayerDataLease lease = coreLibPlugin.getService(PlayerDataLease.class);
            if (repository == null || lease == null) {
                throw new IllegalStateException(
                        "storage.backend=database 但 EmakiCoreLib 数据库服务不可用; 请启用 database.yml 的 enabled 并检查启动日志");
            }
            nutritionDataStore.attachDatabase(repository, lease);
        }
        NutritionService nutritionService = new NutritionService(
                plugin,
                coreLibPlugin.itemSourceService(),
                settingsService,
                nutritionTypeRegistry,
                nutritionDataStore,
                taskScheduler,
                threadOwnership
        );
        GuiService guiService = new GuiService(plugin, executionDispatcher,
                coreLibPlugin.asyncTaskScheduler(), coreLibPlugin.performanceMonitor(),
                coreLibPlugin.guiBackend());
        GuiTemplateLoader guiTemplateLoader = new GuiTemplateLoader(plugin);
        ChatInputService chatInputService = new ChatInputService(plugin, executionDispatcher);
        CookingEditorModule editorModule = new CookingEditorModule(plugin);
        EditorService editorService = new EditorService(plugin, guiService, guiTemplateLoader,
                messageService, chatInputService, editorModule);
        editorModule.bind(editorService);
        return new CookingRuntimeComponents(
                taskScheduler,
                executionDispatcher,
                threadOwnership,
                appConfigLoader,
                languageLoader,
                choppingBoardRecipeLoader,
                wokRecipeLoader,
                grinderRecipeLoader,
                steamerRecipeLoader,
                ovenRecipeLoader,
                juicerRecipeLoader,
                fermentationBarrelRecipeLoader,
                messageService,
                bootstrapService,
                coreLibPlugin.itemSourceService(),
                craftEngineBlockBridge,
                itemsAdderBlockBridge,
                nexoBlockBridge,
                oraxenBlockBridge,
                settingsService,
                blockMatcher,
                stationStateStore,
                recipeService,
                rewardService,
                completionCoordinator,
                inspectService,
                displayService,
                textDisplayService,
                choppingBoardRuntimeService,
                wokRuntimeService,
                grinderRuntimeService,
                steamerRuntimeService,
                ovenRuntimeService,
                juicerRuntimeService,
                fermentationBarrelRuntimeService,
                nutritionTypeLoader,
                nutritionTypeRegistry,
                nutritionDataStore,
                nutritionService,
                guiService,
                guiTemplateLoader,
                chatInputService,
                editorModule,
                editorService
        );
    }

    public void reload(EmakiCookingPlugin plugin) {
        AppConfig previousAppConfig = plugin.appConfigLoader().current();
        String previousLanguage = plugin.languageLoader().currentLanguage();
        try {
            applyReload(plugin);
        } catch (RuntimeException exception) {
            rollbackReload(plugin, previousAppConfig, previousLanguage, exception);
            throw exception;
        }
    }

    private void applyReload(EmakiCookingPlugin plugin) {
        plugin.languageLoader().load();
        plugin.appConfigLoader().load();
        plugin.guiTemplateLoader().load();
        plugin.languageLoader().setLanguage(plugin.appConfig().language());
        plugin.choppingBoardRecipeLoader().load();
        plugin.wokRecipeLoader().load();
        plugin.grinderRecipeLoader().load();
        plugin.steamerRecipeLoader().load();
        plugin.ovenRecipeLoader().load();
        plugin.juicerRecipeLoader().load();
        plugin.fermentationBarrelRecipeLoader().load();
        plugin.nutritionTypeLoader().load();
        plugin.settingsService().reload();
        plugin.recipeService().clearCaches();
        plugin.nutritionTypeRegistry().reload(plugin.nutritionTypeLoader().types());
        plugin.nutritionService().reload();
        plugin.choppingBoardRuntimeService().reload();
        plugin.wokRuntimeService().reload();
        plugin.grinderRuntimeService().reload();
        plugin.steamerRuntimeService().reload();
        plugin.ovenRuntimeService().reload();
        plugin.juicerRuntimeService().reload();
        plugin.fermentationBarrelRuntimeService().reload();
        logStationRecipeCounts(plugin);
    }

    public CompletableFuture<Void> reloadAsync(EmakiCookingPlugin plugin, Consumer<String> progressListener) {
        AsyncTaskScheduler scheduler = EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class).asyncTaskScheduler();
        AppConfig previousAppConfig = plugin.appConfigLoader().current();
        String previousLanguage = plugin.languageLoader().currentLanguage();
        return runReloadPipelineAsync(scheduler, plugin.executionDispatcher(), plugin, new ReloadPipelineConfig<Void, Void>(
                "cooking",
                "config-load",
                plugin.messageService().message("console.reload_loading_configs"),
                () -> {
                    plugin.languageLoader().load();
                    plugin.appConfigLoader().load();
                    plugin.guiTemplateLoader().load();
                    plugin.choppingBoardRecipeLoader().load();
                    plugin.wokRecipeLoader().load();
                    plugin.grinderRecipeLoader().load();
                    plugin.steamerRecipeLoader().load();
                    plugin.ovenRecipeLoader().load();
                    plugin.juicerRecipeLoader().load();
                    plugin.fermentationBarrelRecipeLoader().load();
                    plugin.nutritionTypeLoader().load();
                    ConfigPrecheckReport report = EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class)
                            .configPrecheckService()
                            .checkModule(EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class).configModel(), "cooking");
                    if (!report.success()) {
                        throw new IllegalStateException("Cooking 配置预检失败: "
                                + String.join("; ", report.formatLines(plugin.messageService(), "cooking")));
                    }
                    return null;
                },
                "apply",
                plugin.messageService().message("console.reload_applying"),
                _ -> {
                    plugin.languageLoader().setLanguage(plugin.appConfig().language());
                    plugin.settingsService().reload();
                    plugin.recipeService().clearCaches();
                    plugin.nutritionTypeRegistry().reload(plugin.nutritionTypeLoader().types());
                    plugin.nutritionService().reload();
                    plugin.choppingBoardRuntimeService().reload();
                    plugin.wokRuntimeService().reload();
                    plugin.grinderRuntimeService().reload();
                    plugin.steamerRuntimeService().reload();
                    plugin.ovenRuntimeService().reload();
                    plugin.juicerRuntimeService().reload();
                    plugin.fermentationBarrelRuntimeService().reload();
                    logStationRecipeCounts(plugin);
                    notifyProgress(progressListener, plugin.messageService().message("console.reload_complete"));
                    return null;
                },
                null,
                null,
                failure -> rollbackReload(plugin, previousAppConfig, previousLanguage, failure),
                (stage, ex) -> plugin.messageService().warning(LogTag.RELOAD, "console.reload_stage_failed", Map.of(
                        "stage", stage,
                        "error", AsyncFailures.describe(ex))),
                progressListener
        ));
    }

    private void rollbackReload(EmakiCookingPlugin plugin,
            AppConfig previousAppConfig,
            String previousLanguage,
            Throwable cause) {
        if (previousAppConfig != null) {
            plugin.appConfigLoader().overrideCurrent(previousAppConfig);
        }
        String language = previousLanguage == null || previousLanguage.isBlank()
                ? (previousAppConfig == null ? null : previousAppConfig.language())
                : previousLanguage;
        if (language != null && !language.isBlank()) {
            plugin.languageLoader().setLanguage(language);
        }
        LogTags.send(plugin, LogTag.RELOAD, Level.WARNING, "reload.cooking_reload_failed_rolled_back", Map.of("error", AsyncFailures.describe(cause)));
    }

    private void logStationRecipeCounts(EmakiCookingPlugin plugin) {
        MessageService ms = plugin.messageService();
        logStationCount(ms, ms.message("console.station_name.chopping_board"), plugin.choppingBoardRecipeLoader().all().size());
        logStationCount(ms, ms.message("console.station_name.wok"), plugin.wokRecipeLoader().all().size());
        logStationCount(ms, ms.message("console.station_name.grinder"), plugin.grinderRecipeLoader().all().size());
        logStationCount(ms, ms.message("console.station_name.steamer"), plugin.steamerRecipeLoader().all().size());
        logStationCount(ms, ms.message("console.station_name.oven"), plugin.ovenRecipeLoader().all().size());
        logStationCount(ms, ms.message("console.station_name.juicer"), plugin.juicerRecipeLoader().all().size());
        logStationCount(ms, ms.message("console.station_name.fermentation_barrel"), plugin.fermentationBarrelRecipeLoader().all().size());
    }

    private void logStationCount(MessageService ms, String station, int count) {
        ms.info(LogTag.LOADER, "console.station_recipes_loaded", Map.of("station", station, "count", String.valueOf(count)));
    }

    private AppConfig parseAppConfig(YamlSection configuration) {
        if (configuration == null || configuration.isEmpty()) {
            return AppConfig.defaults();
        }
        AppConfig defaults = AppConfig.defaults();
        return new AppConfig(
                configuration.getString("language", defaults.language()),
                configuration.getString("version", defaults.configVersion()),
                configuration.getBoolean("release_default_data", defaults.releaseDefaultData()),
                configuration.getString("storage.backend", defaults.storageBackend())
        );
    }

    private List<String> staticFiles(EmakiCookingPlugin plugin) {
        List<String> files = new ArrayList<>();
        files.addAll(YamlFiles.listResourcePaths(plugin, "gui"));
        return List.copyOf(files);
    }

    private List<String> defaultDataFiles(EmakiCookingPlugin plugin) {
        List<String> files = new ArrayList<>(YamlFiles.listResourcePaths(plugin, "recipes"));
        files.addAll(YamlFiles.listResourcePaths(plugin, "item_adjustments"));
        files.addAll(YamlFiles.listResourcePaths(plugin, "nutrition"));
        return List.copyOf(files);
    }

    private void registerAssemblyLayer(EmakiCoreLibPlugin coreLibPlugin) {
        coreLibPlugin.namespaceRegistry().register(new EmakiNamespaceDefinition("cooking", 10000, "Cooking"));
    }

}
