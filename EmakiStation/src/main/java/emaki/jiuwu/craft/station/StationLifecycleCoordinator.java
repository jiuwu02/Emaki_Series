package emaki.jiuwu.craft.station;

import java.util.List;

import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.CoreLibHost;
import emaki.jiuwu.craft.corelib.api.data.PlayerDataLease;
import emaki.jiuwu.craft.corelib.api.data.PlayerDomainRepository;
import emaki.jiuwu.craft.corelib.api.bootstrap.BootstrapAccess;
import emaki.jiuwu.craft.corelib.api.chat.ChatInputService;
import emaki.jiuwu.craft.corelib.api.editor.EditorHost;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.execution.ThreadOwnership;
import emaki.jiuwu.craft.corelib.api.gui.GuiService;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.runtime.AbstractLifecycleCoordinator;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.yaml.AsyncYamlAccess;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.station.config.AppConfig;
import emaki.jiuwu.craft.station.config.AppConfigParser;
import emaki.jiuwu.craft.station.definition.StationLoader;
import emaki.jiuwu.craft.station.dismantle.DismantleRecipeLoader;
import emaki.jiuwu.craft.station.dismantle.DismantleService;
import emaki.jiuwu.craft.station.dismantle.DismantleStationLoader;
import emaki.jiuwu.craft.station.editor.StationEditorModule;
import emaki.jiuwu.craft.station.gui.ConfiguredGuiSupport;
import emaki.jiuwu.craft.station.gui.StationGuiService;
import emaki.jiuwu.craft.station.material.BackpackChannel;
import emaki.jiuwu.craft.station.material.MergedMaterialChannel;
import emaki.jiuwu.craft.station.material.OutputDelivery;
import emaki.jiuwu.craft.station.material.StationCapabilities;
import emaki.jiuwu.craft.station.material.StorageChannel;
import emaki.jiuwu.craft.station.queue.QueueService;
import emaki.jiuwu.craft.station.queue.QueueStore;
import emaki.jiuwu.craft.station.queue.QueueTicker;
import emaki.jiuwu.craft.station.queue.QueueUnlockService;
import emaki.jiuwu.craft.station.queue.QueueUnlockStore;
import emaki.jiuwu.craft.station.queue.StationCraftService;
import emaki.jiuwu.craft.station.queue.StationQueueUnlockService;
import emaki.jiuwu.craft.station.recipe.RecipeLoader;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;

final class StationLifecycleCoordinator
        extends AbstractLifecycleCoordinator<EmakiStationPlugin, StationRuntimeComponents> {

    private static final String DEFAULT_PREFIX = "<gray>[ <gradient:#A3E635:#22D3EE>EmakiStation</gradient> ]</gray> ";
    private static final List<String> VERSIONED_FILES = List.of();
    private static final List<String> STATIC_FILES = List.of();
    private static final List<String> DEFAULT_DATA_FILES = List.of("stations/blacksmith.yml",
            "stations/example_altar.yml",
            "gui/station_catalog.yml",
            "gui/station_preview.yml",
            "gui/station_queue.yml",
            "gui/station_dismantle.yml",
            "gui/editor_page_gui.yml",
            "gui/editor_browser_gui.yml",
            "recipes/example_recipe.yml",
            "recipes/example_component_recipe.yml",
            "recipes/example_weapon_recipe.yml",
            "recipes/example_queue_recipe.yml",
            "recipes_dismantle/example_dismantle_recipe.yml",
            "recipes_dismantle/example_component_dismantle_recipe.yml",
            "recipes_dismantle/example_weapon_dismantle_recipe.yml",
            "stations_dismantle/example_dismantle_station.yml",
            "stations_dismantle/example_weapon_dismantle_station.yml",
            "queue_costs.yml");
    private static final List<String> EXTRA_DIRECTORIES =
            List.of("stations", "stations_dismantle", "gui", "recipes", "recipes_dismantle", "data");

    @Override
    public StationRuntimeComponents initialize(EmakiStationPlugin plugin) {
        CoreLibHost coreLibPlugin = EmakiCoreLibApi.requireService(CoreLibHost.class);
        YamlConfigLoader<AppConfig> appConfigLoader = new YamlConfigLoader<>(plugin,
                "config.yml", "config.yml", AppConfig::defaults, AppConfigParser::parse,
                "console.loader_config_load_error", "version");
        appConfigLoader.load();
        AppConfig config = appConfigLoader.current();
        LanguageAccess languageLoader = moduleLanguageLoader(plugin);
        MessageAccess messageService = EmakiCoreLibApi.createModuleMessageAccess(plugin, languageLoader, DEFAULT_PREFIX, true);
        languageLoader.load();
        BootstrapAccess bootstrapService = EmakiCoreLibApi.createBootstrapService(plugin,
                messageService,
                VERSIONED_FILES,
                STATIC_FILES,
                DEFAULT_DATA_FILES,
                EXTRA_DIRECTORIES,
                bootstrapHooks(releaseDefaultData(appConfigLoader, AppConfig::releaseDefaultData),
                        null,
                        null));

        EmakiScheduling scheduling = EmakiCoreLibApi.scheduling();
        ThreadOwnership threadOwnership = EmakiCoreLibApi.requireService(ThreadOwnership.class);
        GuiService guiService = new GuiService(plugin, scheduling,
                coreLibPlugin.asyncTaskScheduler(), coreLibPlugin.performanceMonitor(),
                coreLibPlugin.guiBackend());
        GuiTemplateLoader layoutLoader = new GuiTemplateLoader(plugin);
        StationLoader stationLoader = new StationLoader(plugin, config.queueSettings());
        RecipeLoader recipeLoader = new RecipeLoader(plugin, config.limitSettings().warnMaterialTypes());
        DismantleStationLoader dismantleStationLoader = new DismantleStationLoader(plugin);
        DismantleRecipeLoader dismantleRecipeLoader = new DismantleRecipeLoader(plugin);
        DismantleService dismantleService = new DismantleService(EmakiCoreLibApi.itemSourceService());

        StationCapabilities capabilities = StationCapabilities.probe();
        BackpackChannel backpackChannel = new BackpackChannel(EmakiCoreLibApi.itemSourceService());
        StorageChannel storageChannel = new StorageChannel(EmakiCoreLibApi.itemSourceService(),
                capabilities, config.storageSettings());
        OutputDelivery outputDelivery =
                new OutputDelivery(EmakiCoreLibApi.itemSourceService(), storageChannel);

        MergedMaterialChannel materialChannel = new MergedMaterialChannel(plugin,
                scheduling,
                backpackChannel,
                storageChannel,
                () -> plugin.appConfig().storageSettings().enabled());

        AsyncYamlAccess queueFiles = coreLibPlugin.asyncYamlFiles(plugin);
        QueueStore queueStore = new QueueStore(plugin, () -> queueFiles);
        QueueService queueService = new QueueService(queueStore);
        QueueUnlockStore unlockStore = new QueueUnlockStore(plugin, () -> queueFiles);
        if (config.databaseBackend()) {
            PlayerDomainRepository repository = coreLibPlugin.getService(PlayerDomainRepository.class);
            PlayerDataLease lease = coreLibPlugin.getService(PlayerDataLease.class);
            if (repository == null || lease == null) {
                throw new IllegalStateException(
                        "storage.backend=database 但 EmakiCoreLib 数据库服务不可用; 请启用 database.yml 的 enabled 并检查启动日志");
            }
            queueStore.attachDatabase(repository, lease);
            unlockStore.attachDatabase(repository, lease);
        }

        StationQueueUnlockService purchaseService = new StationQueueUnlockService(
                coreLibPlugin.economyManager(),
                EmakiCoreLibApi.itemSourceService(),
                () -> plugin.appConfig().purchaseSettings(),
                plugin::queueCosts);
        QueueUnlockService unlockService = new QueueUnlockService(unlockStore, purchaseService);
        StationCraftService craftService = new StationCraftService(plugin,
                scheduling,
                queueService,
                backpackChannel,
                storageChannel,
                materialChannel,
                outputDelivery,
                coreLibPlugin.economyManager(),
                plugin::registry,
                () -> plugin.appConfig().limitSettings().maxPendingClaim(),
                () -> plugin.appConfig().persistenceSettings().saveOnSubmit(),
                plugin::debugLogger);
        ConfiguredGuiSupport guiSupport =
                new ConfiguredGuiSupport(() -> layoutLoader, guiService::configuredItemService);
        StationGuiService stationGuiService = new StationGuiService(plugin,
                guiService,
                threadOwnership,
                () -> layoutLoader,
                plugin::registry,
                () -> plugin.appConfig().guiSettings(),
                EmakiCoreLibApi.itemSourceService(),
                materialChannel,
                storageChannel,
                queueService,
                unlockService,
                purchaseService,
                craftService,
                coreLibPlugin.economyManager(),
                plugin.messageService(),
                StationLifecycleCoordinator::resolvePlaceholders,
                guiSupport,
                dismantleService,
                plugin::dismantleRegistry);
        QueueTicker queueTicker = new QueueTicker(plugin,
                scheduling,
                queueService,
                craftService,
                plugin::registry,
                stationGuiService::refreshOpenSessions);
        ChatInputService chatInputService = new ChatInputService(plugin, scheduling);
        StationEditorModule editorModule = new StationEditorModule(plugin);
        EditorHost editorService = EmakiCoreLibApi.createEditorService(plugin, guiService, layoutLoader,
                messageService, chatInputService, editorModule);
        editorModule.bind(editorService);

        return new StationRuntimeComponents(appConfigLoader,
                languageLoader,
                messageService,
                bootstrapService,
                scheduling,
                threadOwnership,
                guiService,
                layoutLoader,
                stationLoader,
                recipeLoader,
                dismantleStationLoader,
                dismantleRecipeLoader,
                dismantleService,
                capabilities,
                backpackChannel,
                storageChannel,
                materialChannel,
                outputDelivery,
                queueStore,
                queueService,
                unlockStore,
                unlockService,
                purchaseService,
                craftService,
                stationGuiService,
                queueTicker,
                chatInputService,
                editorModule,
                editorService);
    }

    private static String resolvePlaceholders(Player player, String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            return PlaceholderAPI.setPlaceholders(player, text);
        }
        return text;
    }
}
