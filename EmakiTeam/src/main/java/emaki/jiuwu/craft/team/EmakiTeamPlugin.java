package emaki.jiuwu.craft.team;

import java.util.List;
import java.util.Map;

import emaki.jiuwu.craft.corelib.EmakiCoreLibPlugin;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.data.SharedStateRepository;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.economy.EconomyManager;
import emaki.jiuwu.craft.corelib.loader.LanguageLoader;
import emaki.jiuwu.craft.corelib.plugin.AbstractConfigurableEmakiPlugin;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.corelib.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.attribute.api.EmakiAttributeApi;
import emaki.jiuwu.craft.attribute.api.extension.ContributionProviderRegistration;
import emaki.jiuwu.craft.team.api.EmakiTeamApi;
import emaki.jiuwu.craft.team.apiimpl.TeamApiBridge;
import emaki.jiuwu.craft.team.bonus.BonusService;
import emaki.jiuwu.craft.team.bonus.OneShotMarks;
import emaki.jiuwu.craft.team.bonus.TeamAttributeProvider;
import emaki.jiuwu.craft.team.bonus.TeamDropListener;
import emaki.jiuwu.craft.team.bonus.TeamExpListener;
import emaki.jiuwu.craft.team.bonus.TeamLevelExpListener;
import emaki.jiuwu.craft.team.command.TeamCommandAdapter;
import emaki.jiuwu.craft.team.command.TeamCommandRouter;
import emaki.jiuwu.craft.team.config.AppConfig;
import emaki.jiuwu.craft.team.listener.ConnectionListener;
import emaki.jiuwu.craft.team.listener.TeamChatListener;
import emaki.jiuwu.craft.team.listener.WarmupListener;
import emaki.jiuwu.craft.team.registry.TeamRegistry;
import emaki.jiuwu.craft.team.service.DungeonMigrateService;
import emaki.jiuwu.craft.team.service.TeamChatService;
import emaki.jiuwu.craft.team.service.TeamService;
import emaki.jiuwu.craft.team.service.TeleportService;
import emaki.jiuwu.craft.team.storage.SharedStateTeamStore;
import emaki.jiuwu.craft.team.storage.StoreConverter;
import emaki.jiuwu.craft.team.storage.TeamStore;
import emaki.jiuwu.craft.team.storage.YamlTeamStore;

public class EmakiTeamPlugin extends AbstractConfigurableEmakiPlugin<AppConfig> {

    private static final String ROOT_COMMAND = "eteam";
    private static final List<String> ROOT_ALIASES = List.of("et");
    private static final String DEFAULT_PREFIX =
            "<gray>[ <gradient:#FF80FF:#00FFFF>EmakiTeam</gradient> ]</gray>";

    private LanguageLoader languageLoader;
    private MessageService messageService;
    private YamlConfigLoader<AppConfig> appConfigLoader;
    private TeamRegistry registry;
    private volatile TeamStore store;
    private TeamService teamService;
    private TeleportService teleportService;
    private TeamChatService chatService;
    private BonusService bonusService;
    private DungeonMigrateService migrateService;
    private ContributionProviderRegistration attributeRegistration;
    private emaki.jiuwu.craft.team.gui.TeamGuiService guiService;
    private emaki.jiuwu.craft.team.integration.TeamIntegrations integrations;
    private TeamApiBridge bridge;
    private TaskToken sweepTimer;

    public EmakiTeamPlugin() {
        super(AppConfig::defaults);
    }

    @Override
    public YamlConfigLoader<AppConfig> appConfigLoader() {
        return appConfigLoader;
    }

    @Override
    public void onEnable() {
        languageLoader = new LanguageLoader(this);
        languageLoader.load();
        messageService = new MessageService(this, languageLoader, DEFAULT_PREFIX, true);
        appConfigLoader = new YamlConfigLoader<>(this, "config.yml", "config.yml",
                AppConfig::defaults, AppConfig::parse, "console.loader_config_load_error", "version");
        appConfigLoader.load();
        registry = new TeamRegistry();
        store = createStore();
        store.loadInto(registry);
        EmakiScheduling scheduling = EmakiCoreLibApi.scheduling();
        EconomyManager economy = new EconomyManager(this);
        teamService = new TeamService(this, registry, store, this::appConfig, messageService, economy, scheduling);
        teleportService = new TeleportService(this, registry, this::appConfig, messageService, scheduling);
        chatService = new TeamChatService(this::appConfig);
        bonusService = new BonusService(this::appConfig, registry);
        migrateService = new DungeonMigrateService(this, registry, this::appConfig, messageService,
                teamService::requestSave);
        OneShotMarks expMarks = new OneShotMarks();
        TeamCommandRouter router = new TeamCommandRouter(teamService, teleportService, chatService,
                messageService, this::appConfig, this::reload, this::convertStores, migrateService::migrate);
        guiService = new emaki.jiuwu.craft.team.gui.TeamGuiService(this, teamService, teleportService,
                chatService, messageService, this::appConfig);
        router.attachGui(guiService);
        registerCommand(ROOT_COMMAND, "EmakiTeam 命令", ROOT_ALIASES,
                new TeamCommandAdapter(router, "emakiteam.use"));
        getServer().getPluginManager().registerEvents(
                new ConnectionListener(teamService, teleportService, chatService), this);
        getServer().getPluginManager().registerEvents(
                new TeamChatListener(teamService, chatService, messageService), this);
        getServer().getPluginManager().registerEvents(new WarmupListener(teleportService), this);
        getServer().getPluginManager().registerEvents(new TeamDropListener(this, bonusService), this);
        getServer().getPluginManager().registerEvents(new TeamExpListener(bonusService, expMarks), this);
        if (getServer().getPluginManager().isPluginEnabled("EmakiLevel")) {
            getServer().getPluginManager().registerEvents(new TeamLevelExpListener(bonusService, expMarks), this);
        }
        attributeRegistration = EmakiAttributeApi.extensions()
                .registerContributionProvider(this, new TeamAttributeProvider(bonusService));
        integrations = new emaki.jiuwu.craft.team.integration.TeamIntegrations(this, messageService);
        integrations.registerAll();
        bridge = new TeamApiBridge(getPluginMeta().getVersion(), teamService, teleportService);
        EmakiTeamApi.install(bridge);
        sweepTimer = scheduling.runGlobalTimer(this, () -> {
            teamService.expireSweep();
            teleportService.expireSweep();
        }, 100L, 100L);
        messageService.info(null, "console.started",
                Map.of("backend", store.backendId(), "teams", registry.teams().size()));
        if (appConfig().integration().dungeonBridge()) {
            messageService.info(null, "console.dungeon_bridge_enabled", Map.of());
        }
    }

    @Override
    public void onDisable() {
        if (sweepTimer != null) {
            sweepTimer.cancel();
            sweepTimer = null;
        }
        if (attributeRegistration != null) {
            attributeRegistration.close();
            attributeRegistration = null;
        }
        if (bonusService != null) {
            bonusService.clearCache();
        }
        if (integrations != null) {
            integrations.close();
            integrations = null;
        }
        if (guiService != null) {
            guiService.shutdown();
            guiService = null;
        }
        if (teleportService != null) {
            teleportService.shutdown();
        }
        if (teamService != null) {
            teamService.flushSave();
        }
        if (bridge != null) {
            EmakiTeamApi.uninstall(bridge);
            bridge = null;
        }
    }

    private TeamStore createStore() {
        if ("database".equalsIgnoreCase(appConfig().storage().backend())) {
            TeamStore database = databaseStore();
            if (database != null) {
                return database;
            }
            messageService.warning(null, "console.database_unavailable", Map.of());
        }
        return new YamlTeamStore(this, messageService, getDataFolder());
    }

    private SharedStateTeamStore databaseStore() {
        SharedStateRepository shared =
                EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class).getService(SharedStateRepository.class);
        return shared == null ? null : new SharedStateTeamStore(this, messageService, shared);
    }

    private void reload() {
        appConfigLoader.load();
        languageLoader.load();
        messageService.info(null, "console.reloaded", Map.of());
    }

    private StoreConverter.Report convertStores(String from, String to) {
        if (from.equals(to)) {
            return null;
        }
        TeamStore source = storeOf(from);
        TeamStore target = storeOf(to);
        if (source == null || target == null) {
            return null;
        }
        StoreConverter.Report report = StoreConverter.convert(source, target, messageService);
        if (report.success()) {
            teamService.setStore(target);
            store = target;
        }
        return report;
    }

    private TeamStore storeOf(String backend) {
        return switch (backend) {
            case "file" -> new YamlTeamStore(this, messageService, getDataFolder());
            case "database" -> databaseStore();
            default -> null;
        };
    }
}
