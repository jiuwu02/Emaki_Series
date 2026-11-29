package emaki.jiuwu.craft.structure;

import emaki.jiuwu.craft.corelib.EmakiCoreLibPlugin;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.bootstrap.BootstrapService;
import emaki.jiuwu.craft.corelib.runtime.AbstractLifecycleCoordinator;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.corelib.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.structure.command.StructureCommandRouter;
import emaki.jiuwu.craft.structure.config.AppConfig;
import emaki.jiuwu.craft.structure.config.AppConfigParser;
import emaki.jiuwu.craft.structure.config.ConfigIssue;
import emaki.jiuwu.craft.structure.furniture.FurnitureSidecarRepository;
import emaki.jiuwu.craft.structure.generate.BlockEntityWriter;
import emaki.jiuwu.craft.structure.generate.GenerationFinalizer;
import emaki.jiuwu.craft.structure.generate.GenerationScheduler;
import emaki.jiuwu.craft.structure.generate.GenerationService;
import emaki.jiuwu.craft.structure.generate.ReplaceMarkerStore;
import emaki.jiuwu.craft.structure.generate.StructureReplaceListener;
import emaki.jiuwu.craft.structure.integration.CustomBlockIdAdapter;
import emaki.jiuwu.craft.structure.integration.FurnitureIdAdapter;
import emaki.jiuwu.craft.structure.integration.furniture.FurniturePlacer;
import emaki.jiuwu.craft.structure.multiblock.InstanceRegistry;
import emaki.jiuwu.craft.structure.multiblock.MultiblockRepository;
import emaki.jiuwu.craft.structure.multiblock.MultiblockService;
import emaki.jiuwu.craft.structure.multiblock.TriggerCooldown;
import emaki.jiuwu.craft.structure.rollback.RollbackService;
import emaki.jiuwu.craft.structure.selection.DisplaySelectionHighlighter;
import emaki.jiuwu.craft.structure.selection.SelectionManager;
import emaki.jiuwu.craft.structure.spawn.SpawnExecutor;
import emaki.jiuwu.craft.structure.spawn.SpawnQueue;
import emaki.jiuwu.craft.structure.spawn.SpawnSidecarRepository;
import emaki.jiuwu.craft.structure.template.ImportLimits;
import emaki.jiuwu.craft.structure.template.StructureTemplateCache;
import emaki.jiuwu.craft.structure.template.TemplateLoadReport;
import emaki.jiuwu.craft.structure.template.TemplateRepository;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.execution.ExecutionDispatcher;

import java.util.List;
import java.util.Map;
import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.structure.log.StructureLogTag;

final class StructureLifecycleCoordinator
        extends AbstractLifecycleCoordinator<EmakiStructurePlugin, StructureRuntimeComponents> {

    private static final String DEFAULT_PREFIX =
            "<gray>[<gradient:#F59E0B:#F97316>EmakiStructure</gradient>]</gray> ";
    // config.yml 的版本同步已统一到 YamlConfigLoader, 此处不再重复登记
    private static final List<String> VERSIONED_FILES = List.of();
    private static final List<String> STATIC_FILES = List.of();
    private static final List<String> DEFAULT_DATA_FILES = List.of();
    private static final List<String> EXTRA_DIRECTORIES =
            List.of("structures", "multiblocks", "spawns", "furniture", "journal", "replaced");

    @Override
    public StructureRuntimeComponents initialize(EmakiStructurePlugin plugin) {
        var coreLibPlugin = EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class);
        var appConfigLoader = new YamlConfigLoader<>(plugin,
                "config.yml", "config.yml", AppConfig::defaults, AppConfigParser::parse,
                "console.loader_config_load_error", "version");
        appConfigLoader.load();
        reportConfigIssues(plugin, appConfigLoader.current());
        appConfigLoader.overrideCurrent(appConfigLoader.current().withoutIssues());
        var languageLoader = moduleLanguageLoader(plugin);
        var messageService = new MessageService(plugin, languageLoader, DEFAULT_PREFIX, true);
        languageLoader.load();
        var bootstrapService = new BootstrapService(plugin, messageService,
                VERSIONED_FILES, STATIC_FILES, DEFAULT_DATA_FILES, EXTRA_DIRECTORIES,
                bootstrapHooks(null, null, null));
        var executionDispatcher = EmakiCoreLibApi.requireService(ExecutionDispatcher.class);

        AppConfig current = appConfigLoader.current();
        var importLimits = toImportLimits(current);
        var templateCache = new StructureTemplateCache(current.cache().maxEntries(),
                current.cache().maxBytes());
        var templateRepository = new TemplateRepository(plugin.dataPath("structures"),
                importLimits, templateCache);
        templateRepository.reload();
        reportTemplateProblems(plugin, templateRepository);
        reportCacheWarnings(plugin, templateRepository);
        messageService.info(LogTag.LOADER, "console.templates_loaded",
                Map.of("count", templateRepository.templateIds().size()));

        var spawnSidecars = new SpawnSidecarRepository(plugin, plugin.getDataFolder().toPath(),
                () -> appConfigLoader.current().spawn());
        var spawnQueue = new SpawnQueue(plugin, executionDispatcher,
                () -> appConfigLoader.current().spawn().batchPerTick());
        var spawnExecutor = new SpawnExecutor(plugin, spawnQueue,
                () -> appConfigLoader.current().generate().entityPolicy(),
                () -> appConfigLoader.current().spawn().respectEntityPolicy());
        spawnQueue.start();

        var highlighter = new DisplaySelectionHighlighter(plugin, executionDispatcher);
        var selectionManager = new SelectionManager(plugin, executionDispatcher,
                () -> appConfigLoader.current().selection().sessionTimeout(), highlighter);
        selectionManager.startSweep();

        var generationScheduler = new GenerationScheduler(plugin, executionDispatcher,
                () -> appConfigLoader.current().generate().maxBlocksPerTick(),
                () -> appConfigLoader.current().generate().adaptiveThrottling(),
                () -> appConfigLoader.current().generate().queueTimeout());
        generationScheduler.start();

        var customBlockAdapter = new CustomBlockIdAdapter();
        var furnitureAdapter = new FurnitureIdAdapter();
        var furniturePlacer = new FurniturePlacer(furnitureAdapter);
        var furnitureSidecars = new FurnitureSidecarRepository(plugin,
                plugin.getDataFolder().toPath(),
                () -> appConfigLoader.current().furniture());
        var blockEntityWriter = new BlockEntityWriter();
        var rollbackService = new RollbackService(plugin, executionDispatcher,
                appConfigLoader::current, blockEntityWriter, furniturePlacer,
                plugin.dataPath("journal"));
        rollbackService.start();
        rollbackService.recoverStartup();
        var generationFinalizer = new GenerationFinalizer(plugin, executionDispatcher,
                blockEntityWriter, spawnSidecars, spawnExecutor, furnitureSidecars,
                furniturePlacer, rollbackService, appConfigLoader::current);
        var generationService = new GenerationService(plugin, executionDispatcher,
                generationScheduler, generationFinalizer, rollbackService, appConfigLoader::current);
        var replaceMarkers = new ReplaceMarkerStore(plugin.dataPath("replaced"));
        var replaceListener = new StructureReplaceListener(plugin, generationService,
                templateRepository, replaceMarkers, appConfigLoader::current);
        var commandRouter = new StructureCommandRouter(plugin, selectionManager,
                generationService, templateRepository, furnitureAdapter, furniturePlacer,
                appConfigLoader::current);

        for (String source : furnitureAdapter.presentSources()) {
            messageService.info(LogTag.LOADER, "console.furniture_source_ready", Map.of("source", source));
        }
        for (String namespace : customBlockAdapter.availableKnownNamespaces()) {
            messageService.info(LogTag.LOADER, "console.custom_block_source_ready",
                    Map.of("namespace", namespace));
        }
        var multiblockRepository = new MultiblockRepository(plugin.dataPath("multiblocks"),
                appConfigLoader::current);
        multiblockRepository.reload();
        reportMultiblockProblems(plugin, multiblockRepository);
        var instanceRegistry = new InstanceRegistry(plugin, executionDispatcher,
                () -> appConfigLoader.current().detection());
        var triggerCooldown = new TriggerCooldown();
        var multiblockService = new MultiblockService(plugin, multiblockRepository,
                instanceRegistry, customBlockAdapter, furnitureAdapter, triggerCooldown,
                appConfigLoader::current);
        multiblockService.startSweep();

        return new StructureRuntimeComponents(messageService, languageLoader, executionDispatcher,
                appConfigLoader, bootstrapService, templateRepository, templateCache,
                spawnSidecars, spawnQueue, spawnExecutor, selectionManager,
                generationScheduler, blockEntityWriter, rollbackService, generationFinalizer,
                generationService, replaceListener, commandRouter,
                customBlockAdapter, furnitureAdapter, furnitureSidecars, multiblockRepository,
                multiblockService);
    }

    int reload(EmakiStructurePlugin plugin) {
        StructureRuntimeComponents components = plugin.components();
        AppConfig previous = components.appConfigLoader().current();
        try {
            YamlFiles.load(components.appConfigLoader().file());
        } catch (RuntimeException exception) {
            plugin.messageService().warning(LogTag.RELOAD, "console.config_reload_failed", Map.of(
                    "file", components.appConfigLoader().file().getName(),
                    "error", String.valueOf(exception.getMessage())));
            return components.templateRepository().templateIds().size();
        }
        components.appConfigLoader().load();
        AppConfig loaded = components.appConfigLoader().current();
        AppConfig repaired = loaded.issues().isEmpty() ? loaded : loaded.repair(previous);
        reportConfigIssues(plugin, repaired);
        components.appConfigLoader().overrideCurrent(repaired.withoutIssues());
        components.generationScheduler().cancelAll("error.generate.cancelled");
        components.selectionManager().clearAllSessions();
        components.multiblockService().clearIndex();
        components.spawnSidecars().reload();
        components.furnitureSidecars().reload();
        components.templateCache().invalidateAll();
        components.templateRepository().reload();
        components.multiblockRepository().reload();
        reportTemplateProblems(plugin, components.templateRepository());
        reportMultiblockProblems(plugin, components.multiblockRepository());
        reportCacheWarnings(plugin, components.templateRepository());
        components.multiblockService().startSweep();
        int count = components.templateRepository().templateIds().size();
        plugin.messageService().info(LogTag.RELOAD, "console.reload_complete", Map.of("count", count));
        return count;
    }

    private static void reportCacheWarnings(EmakiStructurePlugin plugin, TemplateRepository repository) {
        for (String templateId : repository.drainCacheWarnings()) {
            plugin.messageService().warning(StructureLogTag.CACHE, "console.cache_rejected",
                    Map.of("template", templateId));
        }
    }

    private static void reportMultiblockProblems(EmakiStructurePlugin plugin,
            MultiblockRepository repository) {
        for (MultiblockRepository.Problem problem : repository.drainProblems()) {
            if ("error.multiblock.duplicate_id".equals(problem.reasonKey())
                    || "error.multiblock.version_unsupported".equals(problem.reasonKey())) {
                plugin.messageService().severe(null, problem.reasonKey(), problem.placeholders());
            } else {
                plugin.messageService().warning(null, problem.reasonKey(), problem.placeholders());
            }
        }
    }

    private static void reportConfigIssues(EmakiStructurePlugin plugin, AppConfig config) {
        for (ConfigIssue issue : config.issues()) {
            plugin.messageService().warning(LogTag.CONFIG, "console.config_issue", issue.placeholders());
        }
    }

    private static void reportTemplateProblems(EmakiStructurePlugin plugin, TemplateRepository repository) {
        TemplateLoadReport report = repository.report();
        if (!report.hasProblems()) {
            return;
        }
        for (TemplateLoadReport.Problem problem : report.problems()) {
            plugin.messageService().warning(null, "error.template.rejected", Map.of(
                    "file", problem.source(),
                    "reason", plugin.messageService().message(problem.reasonKey(), problem.placeholders())));
        }
        report.clear();
    }

    private static ImportLimits toImportLimits(AppConfig config) {
        ImportLimits defaults = ImportLimits.defaults();
        ImportLimits.LegacyPolicy legacyPolicy = config.template().legacyPolicy() == AppConfig.LegacyPolicy.SKIP
                ? ImportLimits.LegacyPolicy.SKIP
                : ImportLimits.LegacyPolicy.REJECT;
        return new ImportLimits(config.template().importMaxFileBytes(),
                defaults.maxOutputBytes(),
                defaults.maxDepth(),
                config.generate().sizeLimitX(),
                config.generate().sizeLimitY(),
                config.generate().sizeLimitZ(),
                defaults.maxTotalBlocks(),
                config.template().paletteLimit(),
                config.template().blockEntityMaxBytes(),
                legacyPolicy);
    }
}
