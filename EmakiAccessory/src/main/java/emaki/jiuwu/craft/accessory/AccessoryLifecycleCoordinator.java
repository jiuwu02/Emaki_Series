package emaki.jiuwu.craft.accessory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import emaki.jiuwu.craft.accessory.config.AccessorySlotSourceConfig;
import emaki.jiuwu.craft.accessory.config.AppConfig;
import emaki.jiuwu.craft.accessory.config.AppConfigParser;
import emaki.jiuwu.craft.accessory.editor.AccessoryEditorModule;
import emaki.jiuwu.craft.accessory.gui.AccessoryGuiService;
import emaki.jiuwu.craft.accessory.loader.AccessoryPageLoader;
import emaki.jiuwu.craft.accessory.loader.AccessoryPartLoader;
import emaki.jiuwu.craft.accessory.loader.AccessorySetLoader;
import emaki.jiuwu.craft.accessory.model.AccessoryPage;
import emaki.jiuwu.craft.accessory.persistence.AccessoryDataFile;
import emaki.jiuwu.craft.accessory.provider.AccessoryProviderRegistrar;
import emaki.jiuwu.craft.accessory.service.AccessoryAdminService;
import emaki.jiuwu.craft.accessory.service.AccessoryContributionService;
import emaki.jiuwu.craft.accessory.service.AccessoryPageRegistry;
import emaki.jiuwu.craft.accessory.service.AccessoryPartRegistry;
import emaki.jiuwu.craft.accessory.service.AccessorySetService;
import emaki.jiuwu.craft.accessory.service.AccessoryUniqueService;
import emaki.jiuwu.craft.accessory.service.AccessoryWriteSessionRegistry;
import emaki.jiuwu.craft.accessory.service.PlayerAccessoryStore;
import emaki.jiuwu.craft.corelib.api.CoreLibHost;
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
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.data.PlayerDataLease;
import emaki.jiuwu.craft.corelib.api.data.PlayerDomainRepository;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;

final class AccessoryLifecycleCoordinator
        extends AbstractLifecycleCoordinator<EmakiAccessoryPlugin, AccessoryRuntimeComponents> {

    private static final String DEFAULT_PREFIX =
            "<gray>[ <gradient:#F472B6:#C084FC>EmakiAccessory</gradient> ]</gray> ";
    private static final List<String> VERSIONED_FILES =
            List.of("lang/zh_CN.yml", "lang/en_US.yml");
    private static final List<String> STATIC_FILES = List.of("gui/accessory_gui.yml");
    private static final List<String> DEFAULT_DATA_FILES =
            List.of("parts.yml", "sets/example_set.yml", "pages/main.yml", "pages/secondary.yml",
                    "pages/example_battle.yml", "pages/example_collection.yml", "sets/example_ring_set.yml",
                    "gui/editor_page_gui.yml", "gui/editor_browser_gui.yml");
    private static final List<String> EXTRA_DIRECTORIES = List.of("gui", "sets", "pages", "data");

    @Override
    public AccessoryRuntimeComponents initialize(EmakiAccessoryPlugin plugin) {
        CoreLibHost coreLibPlugin = EmakiCoreLibApi.requireService(CoreLibHost.class);

        YamlConfigLoader<AppConfig> appConfigLoader = new YamlConfigLoader<>(
                plugin, "config.yml", "config.yml", AppConfig::defaults, section -> parseAppConfig(plugin, section),
                "console.loader_config_load_error", "version");
        appConfigLoader.load();
        AppConfig appConfig = appConfigLoader.current();

        LanguageAccess languageLoader = moduleLanguageLoader(plugin);
        MessageAccess messageService = EmakiCoreLibApi.createModuleMessageAccess(plugin, languageLoader, DEFAULT_PREFIX, true);
        languageLoader.load();

        BootstrapAccess bootstrapService = EmakiCoreLibApi.createBootstrapService(
                plugin,
                messageService,
                VERSIONED_FILES,
                STATIC_FILES,
                DEFAULT_DATA_FILES,
                EXTRA_DIRECTORIES,
                bootstrapHooks(releaseDefaultData(appConfigLoader, AppConfig::releaseDefaultData), null, null));

        EmakiScheduling scheduling = EmakiCoreLibApi.scheduling();
        ThreadOwnership threadOwnership = EmakiCoreLibApi.requireService(ThreadOwnership.class);

        GuiService guiService = new GuiService(plugin, scheduling,
                coreLibPlugin.asyncTaskScheduler(), coreLibPlugin.performanceMonitor(),
                coreLibPlugin.guiBackend());
        GuiTemplateLoader guiTemplateLoader = new GuiTemplateLoader(plugin);

        AccessoryPartLoader partLoader = new AccessoryPartLoader(plugin, messageService);
        AccessorySetLoader setLoader = new AccessorySetLoader(plugin);
        AccessoryPageLoader pageLoader = new AccessoryPageLoader(plugin);

        AsyncYamlAccess accessoryFiles = coreLibPlugin.asyncYamlFiles(plugin);
        AccessoryDataFile dataFile = new AccessoryDataFile(
                plugin.getLogger(), plugin.dataPath("data"),
                () -> plugin.pageRegistry().firstPageId());
        PlayerAccessoryStore accessoryStore = new PlayerAccessoryStore(
                plugin.getLogger(), accessoryFiles, dataFile);
        if (appConfig.databaseBackend()) {
            PlayerDomainRepository repository = coreLibPlugin.getService(PlayerDomainRepository.class);
            PlayerDataLease lease = coreLibPlugin.getService(PlayerDataLease.class);
            if (repository == null || lease == null) {
                throw new IllegalStateException(
                        "storage.backend=database 但 EmakiCoreLib 数据库服务不可用; 请启用 database.yml 的 enabled 并检查启动日志");
            }
            accessoryStore.attachDatabase(repository, lease);
        }

        AccessoryUniqueService uniqueService = new AccessoryUniqueService(appConfig.unique());
        AccessorySetService setService = new AccessorySetService();
        AccessoryContributionService contributionService = new AccessoryContributionService(setService,
                plugin::debugLogger);
        AccessoryGuiService accessoryGuiService = new AccessoryGuiService(guiService, messageService);
        AccessoryWriteSessionRegistry writeSessions = new AccessoryWriteSessionRegistry();
        AccessoryAdminService adminService = new AccessoryAdminService(plugin.getLogger(), accessoryStore);
        AccessoryProviderRegistrar providerRegistrar = new AccessoryProviderRegistrar(
                plugin, contributionService, plugin.getLogger());

        ChatInputService chatInputService = new ChatInputService(plugin, scheduling);
        AccessoryEditorModule editorModule = new AccessoryEditorModule(plugin);
        EditorHost editorService = EmakiCoreLibApi.createEditorService(plugin, guiService, guiTemplateLoader,
                messageService, chatInputService, editorModule);
        editorModule.bind(editorService);

        return new AccessoryRuntimeComponents(
                appConfigLoader,
                languageLoader,
                messageService,
                bootstrapService,
                scheduling,
                threadOwnership,
                guiService,
                guiTemplateLoader,
                partLoader,
                setLoader,
                pageLoader,
                uniqueService,
                accessoryStore,
                setService,
                contributionService,
                accessoryGuiService,
                writeSessions,
                adminService,
                providerRegistrar,
                chatInputService,
                editorModule,
                editorService);
    }

    int reload(EmakiAccessoryPlugin plugin) {
        plugin.appConfigLoader().load();
        plugin.languageLoader().load();
        plugin.languageLoader().setLanguage(plugin.appConfig().language());
        plugin.partLoader().load();
        plugin.guiTemplateLoader().load();
        plugin.setLoader().load();
        plugin.pageLoader().load();

        Map<String, String> rejected = new LinkedHashMap<>();
        AccessoryPartRegistry registry = AccessoryPartRegistry.of(plugin.partLoader().parts(), rejected);
        rejected.forEach((partId, collidingId) -> plugin.messageService().warning(
                LogTag.LOADER, "accessory.part_instance_conflict",
                Map.of("part", partId, "slot", collidingId)));
        AccessoryPageRegistry pages = AccessoryPageRegistry.of(plugin.pageLoader().all(), registry);
        if (pages.isEmpty()) {
            plugin.messageService().warning(LogTag.LOADER, "accessory.pages_missing", Map.of());
        }
        warnUnknownPageParts(plugin, registry, pages);

        AccessorySlotSourceConfig slotSources = plugin.appConfig().slotSources();
        slotSources.patternErrors().forEach((pattern, error) -> plugin.messageService().warning(
                LogTag.LOADER, "accessory.invalid_slot_pattern",
                Map.of("pattern", pattern, "error", error)));

        plugin.uniqueService().reconfigure(plugin.appConfig().unique());
        plugin.setService().reconfigure(plugin.setLoader().all());
        plugin.contributionService().reconfigure(registry, pages, slotSources);
        plugin.contributionService().invalidateAll();
        plugin.accessoryGuiService().reconfigure(plugin.guiTemplateLoader(), registry, pages);
        plugin.partRegistry(registry);
        plugin.pageRegistry(pages);
        return registry.slotCount();
    }

    private void warnUnknownPageParts(EmakiAccessoryPlugin plugin,
            AccessoryPartRegistry registry,
            AccessoryPageRegistry pages) {
        for (String pageId : pages.pageIds()) {
            AccessoryPage page = pages.page(pageId);
            if (page == null) {
                continue;
            }
            for (String partId : page.parts()) {
                if (registry.slotInstanceIdsOf(partId).isEmpty()) {
                    plugin.messageService().warning(LogTag.LOADER, "accessory.page_unknown_part",
                            Map.of("page", pageId, "part", partId));
                }
            }
        }
    }

    private AppConfig parseAppConfig(EmakiAccessoryPlugin plugin, YamlSection section) {
        return AppConfigParser.parse(section);
    }
}
