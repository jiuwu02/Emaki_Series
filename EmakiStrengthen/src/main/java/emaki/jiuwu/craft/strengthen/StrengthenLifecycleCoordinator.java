package emaki.jiuwu.craft.strengthen;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.bukkit.Bukkit;

import emaki.jiuwu.craft.corelib.EmakiCoreLibPlugin;
import emaki.jiuwu.craft.corelib.async.AsyncTaskScheduler;
import emaki.jiuwu.craft.corelib.api.assembly.EmakiNamespaceDefinition;
import emaki.jiuwu.craft.corelib.api.data.PlayerDataLease;
import emaki.jiuwu.craft.corelib.api.data.PlayerDomainRepository;
import emaki.jiuwu.craft.corelib.bootstrap.BootstrapService;
import emaki.jiuwu.craft.corelib.chat.ChatInputService;
import emaki.jiuwu.craft.corelib.config.precheck.ConfigCommitGate;
import emaki.jiuwu.craft.corelib.editor.EditorService;
import emaki.jiuwu.craft.corelib.execution.ExecutionDispatcher;
import emaki.jiuwu.craft.corelib.execution.ThreadOwnership;
import emaki.jiuwu.craft.corelib.gui.GuiTemplateLoader;
import emaki.jiuwu.craft.corelib.gui.GuiService;
import emaki.jiuwu.craft.strengthen.integration.StrengthenAttributeBridge;
import emaki.jiuwu.craft.strengthen.integration.StrengthenAttributeBridgeHolder;
import emaki.jiuwu.craft.corelib.loader.LanguageLoader;
import emaki.jiuwu.craft.corelib.pdc.PdcService;
import emaki.jiuwu.craft.corelib.runtime.AbstractLifecycleCoordinator;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.corelib.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.api.math.Numbers;
import emaki.jiuwu.craft.strengthen.config.AppConfig;
import emaki.jiuwu.craft.strengthen.editor.StrengthenEditorModule;
import emaki.jiuwu.craft.strengthen.enhancement.EnhancementAttemptService;
import emaki.jiuwu.craft.strengthen.enhancement.affix.AffixGuiService;
import emaki.jiuwu.craft.strengthen.enhancement.affix.AffixLayerCodec;
import emaki.jiuwu.craft.strengthen.enhancement.mastery.MasteryLayerCodec;
import emaki.jiuwu.craft.strengthen.enhancement.mastery.MasteryProgressService;
import emaki.jiuwu.craft.strengthen.enhancement.affix.AffixSelectionService;
import emaki.jiuwu.craft.strengthen.enhancement.affix.AffixTargetProvider;
import emaki.jiuwu.craft.strengthen.enhancement.pity.InMemoryPityStateStore;
import emaki.jiuwu.craft.strengthen.enhancement.progression.EnhancementProgressionResolver;
import emaki.jiuwu.craft.strengthen.enhancement.recipe.EnhancementRecipeLoader;
import emaki.jiuwu.craft.strengthen.enhancement.target.EnhancementTargetRegistry;
import emaki.jiuwu.craft.strengthen.enhancement.target.EquipmentTargetProvider;
import emaki.jiuwu.craft.strengthen.loader.StrengthenRecipeLoader;
import emaki.jiuwu.craft.strengthen.service.ChanceCalculator;
import emaki.jiuwu.craft.strengthen.service.StrengthenActionCoordinator;
import emaki.jiuwu.craft.strengthen.service.StrengthenAttemptService;
import emaki.jiuwu.craft.strengthen.service.StrengthenEconomyService;
import emaki.jiuwu.craft.strengthen.service.StrengthenGuiService;
import emaki.jiuwu.craft.strengthen.service.StrengthenRefreshService;
import emaki.jiuwu.craft.strengthen.service.StrengthenRecipeResolver;
import emaki.jiuwu.craft.strengthen.service.StrengthenSnapshotBuilder;
import emaki.jiuwu.craft.strengthen.service.StrengthenTransferService;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.log.LogTags;
import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.strengthen.log.StrengthenLogTag;
import java.util.logging.Level;

final class StrengthenLifecycleCoordinator extends AbstractLifecycleCoordinator<EmakiStrengthenPlugin, StrengthenRuntimeComponents> {

    private static final String DEFAULT_PREFIX = "<gray>[ <gradient:#3636F5:#E02492>EmakiStrengthen</gradient> ]</gray>";
    private static final String PDC_ATTRIBUTE_SOURCE_ID = "strengthen";
    private static final String AFFIX_PDC_ATTRIBUTE_SOURCE_ID = AffixTargetProvider.ATTRIBUTE_SOURCE_ID;
    private static final List<String> VERSIONED_FILES = List.of("lang/zh_CN.yml", "lang/en_US.yml");
    private static final List<String> STATIC_FILES = List.of("gui/strengthen_gui.yml", "gui/affix_strengthen_gui.yml",
            "gui/editor_page_gui.yml", "gui/editor_browser_gui.yml");
    private static final List<String> DEFAULT_DATA_FILES = List.of("recipes/example_branch_recipe.yml", "recipes/example_recipe.yml",
            "recipes/example_armor_recipe.yml",
            "enhancement_recipes/example_enhancement_recipe.yml", "enhancement_recipes/example_affix_recipe.yml",
            "enhancement_recipes/example_gem.yml", "enhancement_recipes/example_pity_recipe.yml",
            "enhancement_recipes/example_armor_affix.yml", "enhancement_recipes/example_weapon_affix.yml",
            "enhancement_recipes/example_upgradeable_gem.yml");

    @Override
    public StrengthenRuntimeComponents initialize(EmakiStrengthenPlugin plugin) {
        EmakiCoreLibPlugin coreLibPlugin = EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class);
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
        StrengthenRecipeLoader recipeLoader = new StrengthenRecipeLoader(plugin);
        GuiTemplateLoader guiTemplateLoader = new GuiTemplateLoader(plugin);
        MessageService messageService = new MessageService(plugin, languageLoader, DEFAULT_PREFIX, true);
        BootstrapService bootstrapService = new BootstrapService(
                plugin,
                messageService,
                VERSIONED_FILES,
                STATIC_FILES,
                DEFAULT_DATA_FILES,
                List.of(),
                bootstrapHooks(() -> plugin.appConfig().releaseDefaultData(), null,
                        null)
        );
        GuiService guiService = new GuiService(plugin, executionDispatcher, coreLibPlugin.asyncTaskScheduler(), coreLibPlugin.performanceMonitor(), coreLibPlugin.guiBackend());
        StrengthenAttributeBridge pdcAttributeGateway = new StrengthenAttributeBridgeHolder(plugin.getLogger());
        pdcAttributeGateway.syncRegistration(PDC_ATTRIBUTE_SOURCE_ID);
        StrengthenAttributeBridge affixAttributeGateway = new StrengthenAttributeBridgeHolder(plugin.getLogger());
        affixAttributeGateway.syncRegistration(AFFIX_PDC_ATTRIBUTE_SOURCE_ID);
        StrengthenRecipeResolver recipeResolver = new StrengthenRecipeResolver(
                plugin,
                coreLibPlugin.itemAssemblyService(),
                coreLibPlugin.itemSourceService()
        );
        ChanceCalculator chanceCalculator = new ChanceCalculator();
        StrengthenEconomyService economyService = new StrengthenEconomyService(
                plugin,
                coreLibPlugin::economyManager,
                coreLibPlugin.itemSourceService()
        );
        StrengthenSnapshotBuilder snapshotBuilder = new StrengthenSnapshotBuilder();
        StrengthenActionCoordinator actionCoordinator = new StrengthenActionCoordinator(plugin);
        StrengthenAttemptService attemptService = new StrengthenAttemptService(
                plugin,
                recipeResolver,
                chanceCalculator,
                economyService,
                snapshotBuilder,
                actionCoordinator,
                coreLibPlugin.itemAssemblyService(),
                threadOwnership,
                coreLibPlugin.placeholderRegistry()
        );
        StrengthenTransferService transferService = new StrengthenTransferService(plugin, attemptService);
        StrengthenRefreshService refreshService = new StrengthenRefreshService(plugin, attemptService, executionDispatcher);
        StrengthenGuiService strengthenGuiService = new StrengthenGuiService(plugin, guiService, attemptService, threadOwnership);
        EnhancementRecipeLoader enhancementRecipeLoader = new EnhancementRecipeLoader(plugin);
        EnhancementTargetRegistry enhancementTargetRegistry = new EnhancementTargetRegistry();
        PdcService strengthenPdcService = new PdcService("emaki_strengthen", "pdc", plugin.debugLogger());
        MasteryLayerCodec masteryLayerCodec = new MasteryLayerCodec(strengthenPdcService);
        MasteryProgressService masteryProgressService = new MasteryProgressService(plugin, masteryLayerCodec);
        enhancementTargetRegistry.register(new EquipmentTargetProvider(plugin, masteryLayerCodec));
        AffixLayerCodec affixLayerCodec = new AffixLayerCodec(strengthenPdcService);
        AffixSelectionService affixSelectionService = new AffixSelectionService(plugin, affixLayerCodec);
        AffixTargetProvider affixTargetProvider = new AffixTargetProvider(
                plugin,
                affixLayerCodec,
                affixSelectionService,
                affixAttributeGateway,
                masteryLayerCodec
        );
        enhancementTargetRegistry.register(affixTargetProvider);
        InMemoryPityStateStore pityStateStore = new InMemoryPityStateStore(
                plugin.getDataFolder().toPath().resolve("pity-state.properties"));
        if (appConfigLoader.current().databaseBackend()) {
            PlayerDomainRepository repository = coreLibPlugin.getService(PlayerDomainRepository.class);
            PlayerDataLease lease = coreLibPlugin.getService(PlayerDataLease.class);
            if (repository == null || lease == null) {
                throw new IllegalStateException(
                        "storage.backend=database 但 EmakiCoreLib 数据库服务不可用; 请启用 database.yml 的 enabled 并检查启动日志");
            }
            pityStateStore.attachDatabase(repository);
        }
        pityStateStore.loadFromDisk();
        EnhancementAttemptService enhancementAttemptService = new EnhancementAttemptService(
                plugin,
                enhancementTargetRegistry,
                pityStateStore,
                new EnhancementProgressionResolver(),
                affixLayerCodec,
                masteryProgressService
        );
        AffixGuiService affixGuiService = new AffixGuiService(
                plugin,
                guiService,
                threadOwnership,
                affixSelectionService,
                affixLayerCodec
        );
        ChatInputService chatInputService = new ChatInputService(plugin, executionDispatcher);
        StrengthenEditorModule editorModule = new StrengthenEditorModule(plugin);
        EditorService editorService = new EditorService(plugin, guiService, guiTemplateLoader,
                messageService, chatInputService, editorModule);
        editorModule.bind(editorService);
        return new StrengthenRuntimeComponents(
                executionDispatcher,
                threadOwnership,
                appConfigLoader,
                languageLoader,
                recipeLoader,
                guiTemplateLoader,
                messageService,
                bootstrapService,
                guiService,
                coreLibPlugin.itemSourceService(),
                pdcAttributeGateway,
                affixAttributeGateway,
                recipeResolver,
                chanceCalculator,
                economyService,
                snapshotBuilder,
                actionCoordinator,
                attemptService,
                transferService,
                refreshService,
                strengthenGuiService,
                enhancementRecipeLoader,
                enhancementTargetRegistry,
                pityStateStore,
                enhancementAttemptService,
                affixSelectionService,
                affixGuiService,
                masteryProgressService,
                chatInputService,
                editorModule,
                editorService
        );
    }

    public void reload(EmakiStrengthenPlugin plugin, boolean closeInventories) {
        if (!freezeAndDrain(plugin, closeInventories, "reload")) {
            resumeAccepting(plugin);
            return;
        }
        try {

            ConfigCommitGate.Result gate = ConfigCommitGate.commit(
                    plugin.messageService(),
                    "strengthen",
                    plugin.appConfigLoader()::current,
                    () -> {
                        plugin.languageLoader().load();
                        AppConfig candidate = plugin.appConfigLoader().load();
                        plugin.recipeLoader().load();
                        plugin.enhancementRecipeLoader().load();
                        plugin.guiTemplateLoader().load();
                        return candidate;
                    },
                    plugin.appConfigLoader()::overrideCurrent);
            if (gate.rejected()) {

                return;
            }
            plugin.languageLoader().setLanguage(plugin.appConfig().language());
            StrengthenRecipeResolver.clearPatternCache();
            if (plugin.pityStateStore() != null) {
                plugin.pityStateStore().saveToDisk();
            }
            plugin.pdcAttributeGateway().syncRegistration(PDC_ATTRIBUTE_SOURCE_ID);
            plugin.affixAttributeGateway().syncRegistration(AFFIX_PDC_ATTRIBUTE_SOURCE_ID);
            plugin.messageService().info(LogTag.INTEGRATION, "console.pdc_source_registered", Map.of("source", PDC_ATTRIBUTE_SOURCE_ID));
            plugin.messageService().info(LogTag.INTEGRATION, "console.pdc_source_registered", Map.of("source", AFFIX_PDC_ATTRIBUTE_SOURCE_ID));
            plugin.refreshService().refreshOnlinePlayers();
            plugin.messageService().info(LogTag.LOADER, "console.recipes_loaded", Map.of(
                    "count", String.valueOf(plugin.recipeLoader().all().size())
            ));
        } finally {
            resumeAccepting(plugin);
        }
    }

    public CompletableFuture<Void> reloadAsync(EmakiStrengthenPlugin plugin, boolean closeInventories, Consumer<String> progressListener) {
        AsyncTaskScheduler scheduler = EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class).asyncTaskScheduler();
        if (scheduler == null) {
            reload(plugin, closeInventories);
            return CompletableFuture.completedFuture(null);
        }
        if (!freezeAndDrain(plugin, false, "reload-async")) {
            resumeAccepting(plugin);
            return CompletableFuture.failedFuture(new IllegalStateException("强化操作未能排空"));
        }

        CompletableFuture<Void> closeSessions = closeInventories && plugin.strengthenGuiService() != null
                ? plugin.strengthenGuiService().clearAllSessionsAsync()
                : CompletableFuture.completedFuture(null);
        notifyProgress(progressListener, plugin.messageService().message("console.reload_loading_files"));

        return closeSessions.thenCompose(_ -> runReloadStageAsync(scheduler, new ReloadStageConfig<>(
                "strengthen", "config-load", plugin.messageService().message("console.reload_loading_configs"), progressListener,
                () -> {
                    ConfigCommitGate.Result gate = ConfigCommitGate.commit(
                            plugin.messageService(),
                            "strengthen",
                            plugin.appConfigLoader()::current,
                            () -> {
                                plugin.languageLoader().load();
                                AppConfig candidate = plugin.appConfigLoader().load();
                                plugin.recipeLoader().load();
                                plugin.enhancementRecipeLoader().load();
                                plugin.guiTemplateLoader().load();
                                return candidate;
                            },
                            plugin.appConfigLoader()::overrideCurrent);
                    if (gate.rejected()) {

                        throw new IllegalStateException("强化配置预检失败: "
                                + String.join("; ", gate.failures()));
                    }
                },
                null, (stage, ex) -> plugin.messageService().warning(LogTag.RELOAD, "console.reload_stage_failed",
                        Map.of("stage", stage, "error", String.valueOf(ex.getMessage())))
        )).thenCompose(_ -> {
            notifyProgress(progressListener, plugin.messageService().message("console.reload_applying"));
            return submitGlobalStage(plugin, () -> {
                plugin.languageLoader().setLanguage(plugin.appConfig().language());
                StrengthenRecipeResolver.clearPatternCache();
                if (plugin.pityStateStore() != null) {
                    plugin.pityStateStore().saveToDisk();
                }
                plugin.pdcAttributeGateway().syncRegistration(PDC_ATTRIBUTE_SOURCE_ID);
                plugin.affixAttributeGateway().syncRegistration(AFFIX_PDC_ATTRIBUTE_SOURCE_ID);
                plugin.messageService().info(LogTag.INTEGRATION, "console.pdc_source_registered", Map.of("source", PDC_ATTRIBUTE_SOURCE_ID));
                plugin.messageService().info(LogTag.INTEGRATION, "console.pdc_source_registered", Map.of("source", AFFIX_PDC_ATTRIBUTE_SOURCE_ID));
                plugin.refreshService().refreshOnlinePlayers();
                plugin.messageService().info(LogTag.LOADER, "console.recipes_loaded", Map.of(
                        "count", String.valueOf(plugin.recipeLoader().all().size())
                ));
                notifyProgress(progressListener, plugin.messageService().message("console.reload_complete"));
            });
        })).whenComplete((_, _) -> resumeAccepting(plugin));
    }

    private CompletableFuture<Void> submitGlobalStage(EmakiStrengthenPlugin plugin, Runnable stage) {
        try {
            return plugin.executionDispatcher().submitGlobal(plugin, () -> {
                stage.run();
                return null;
            });
        } catch (Throwable throwable) {
            CompletableFuture<Void> failed = new CompletableFuture<>();
            failed.completeExceptionally(throwable);
            return failed;
        }
    }

    public void shutdown(EmakiStrengthenPlugin plugin) {
        freezeAndDrain(plugin, true, "shutdown");
        if (plugin.pityStateStore() != null) {
            plugin.pityStateStore().saveToDisk();
        }
        EmakiCoreLibPlugin coreLibPlugin = EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class);
        coreLibPlugin.namespaceRegistry().unregister("strengthen");
        if (plugin.pdcAttributeGateway() != null) {
            plugin.pdcAttributeGateway().shutdown();
        }
        if (plugin.affixAttributeGateway() != null) {
            plugin.affixAttributeGateway().shutdown();
        }
    }

    private boolean freezeAndDrain(EmakiStrengthenPlugin plugin, boolean closeInventories, String phase) {
        if (plugin == null) {
            return false;
        }
        if (plugin.attemptService() != null) {
            plugin.attemptService().freezeAccepting();
        }
        if (plugin.enhancementAttemptService() != null) {
            plugin.enhancementAttemptService().freezeAccepting();
        }
        boolean attemptsDrained = plugin.attemptService() == null
                || plugin.attemptService().drain(5L, TimeUnit.SECONDS);
        boolean enhancementsDrained = plugin.enhancementAttemptService() == null
                || plugin.enhancementAttemptService().drain(5L, TimeUnit.SECONDS);
        if (closeInventories && plugin.strengthenGuiService() != null) {
            plugin.strengthenGuiService().clearAllSessions();
        }
        if (closeInventories && plugin.affixGuiService() != null) {
            plugin.affixGuiService().clearAllSessions();
        }
        if (!attemptsDrained || !enhancementsDrained) {
            LogTags.send(plugin, StrengthenLogTag.LIFECYCLE, Level.WARNING, "lifecycle.strengthen_drain_incomplete", Map.of("phase", phase, "attempts", (plugin.attemptService() == null ? Map.of() : plugin.attemptService().journalSnapshot()), "enhancements", (plugin.enhancementAttemptService() == null
                            ? Map.of() : plugin.enhancementAttemptService().journalSnapshot())));
            return false;
        }
        return true;
    }

    private void resumeAccepting(EmakiStrengthenPlugin plugin) {
        if (plugin == null) {
            return;
        }
        if (plugin.attemptService() != null) {
            plugin.attemptService().resumeAccepting();
        }
        if (plugin.enhancementAttemptService() != null) {
            plugin.enhancementAttemptService().resumeAccepting();
        }
    }

    private AppConfig parseAppConfig(YamlSection configuration) {
        if (configuration == null || configuration.getKeys(false).isEmpty()) {
            return AppConfig.defaults();
        }
        AppConfig defaults = AppConfig.defaults();
        return new AppConfig(
                configuration.getString("language", defaults.language()),
                configuration.getString("version", defaults.configVersion()),
                configuration.getBoolean("release_default_data", defaults.releaseDefaultData()),
                configuration.getInt("local_broadcast_radius", defaults.localBroadcastRadius()),
                parseIntegerList(configuration.getSection("broadcast.local_stars"), configuration.get("broadcast.local_stars"), defaults.localBroadcastStars()),
                parseIntegerList(configuration.getSection("broadcast.global_stars"), configuration.get("broadcast.global_stars"), defaults.globalBroadcastStars()),
                parseSuccessRates(configuration.getSection("success_rates"), defaults.successRates()),
                configuration.getInt("affix.max_level", defaults.affixMaxLevel()),
                configuration.getInt("affix.capacity_max", defaults.affixCapacityMax()),
                configuration.getInt("affix.capacity_cost_per_level", defaults.affixCapacityCostPerLevel()),
                configuration.getDouble("affix.bonus_per_level", defaults.affixBonusPerLevel()),
                configuration.getBoolean("enhancement.reject_container_target",
                        defaults.enhancementRejectContainerTarget()),
                parseEnhancementTuning(configuration, defaults.enhancementTuning()),
                configuration.getString("storage.backend", defaults.storageBackend())
        );
    }

    private AppConfig.EnhancementTuning parseEnhancementTuning(YamlSection configuration,
            AppConfig.EnhancementTuning defaults) {
        return new AppConfig.EnhancementTuning(
                configuration.getBoolean("enhancement.reject_container_material",
                        defaults.rejectContainerMaterial()),
                configuration.getDouble("enhancement.diminishing_returns.per_level",
                        defaults.diminishingPerLevel()),
                configuration.getInt("enhancement.diminishing_returns.start_level",
                        defaults.diminishingStartLevel()),
                configuration.getDouble("enhancement.cost_growth.per_level", defaults.costGrowthPerLevel()),
                configuration.getDouble("enhancement.cost_growth.max_multiplier",
                        defaults.costGrowthMaxMultiplier()),
                configuration.getDouble("enhancement.min_success_rate", defaults.minSuccessRate()),
                configuration.getInt("enhancement.failure_demotion.levels", defaults.failureDemotionLevels()),
                configuration.getInt("enhancement.failure_demotion.floor_level",
                        defaults.failureDemotionFloor()),
                configuration.getInt("enhancement.pity_retry.interval_ticks",
                        (int) defaults.pityRetryIntervalTicks()),
                configuration.getInt("enhancement.pity_retry.max_attempts", defaults.pityRetryMaxAttempts()),
                configuration.getDouble("enhancement.mastery.exp_per_attempt",
                        defaults.masteryExpPerAttempt()),
                configuration.getDouble("enhancement.mastery.exp_per_success",
                        defaults.masteryExpPerSuccess()),
                configuration.getInt("enhancement.mastery.soft_cap", defaults.masterySoftCap())
        );
    }

    private Map<Integer, Double> parseSuccessRates(YamlSection section, Map<Integer, Double> fallback) {
        Map<Integer, Double> rates = new LinkedHashMap<>();
        if (section != null) {
            for (String key : section.getKeys(false)) {
                Integer star = Numbers.tryParseInt(key, null);
                Double value = Numbers.tryParseDouble(section.get(key), null);
                if (star != null && value != null) {
                    rates.put(star, value);
                }
            }
        }
        return rates.isEmpty() ? fallback : Map.copyOf(rates);
    }

    private List<Integer> parseIntegerList(YamlSection section, Object raw, Set<Integer> fallback) {
        List<Integer> values = new ArrayList<>();
        if (section != null) {
            for (String key : section.getKeys(false)) {
                Integer value = Numbers.tryParseInt(section.get(key), null);
                if (value != null) {
                    values.add(value);
                }
            }
        } else if (raw instanceof Iterable<?> iterable) {
            for (Object entry : iterable) {
                Integer value = Numbers.tryParseInt(entry, null);
                if (value != null) {
                    values.add(value);
                }
            }
        }
        if (values.isEmpty()) {
            return List.copyOf(fallback);
        }
        return List.copyOf(values);
    }


    private void registerAssemblyLayer(EmakiCoreLibPlugin coreLibPlugin) {
        coreLibPlugin.namespaceRegistry().register(new EmakiNamespaceDefinition("strengthen", 200, "Strengthen"));
    }

}
