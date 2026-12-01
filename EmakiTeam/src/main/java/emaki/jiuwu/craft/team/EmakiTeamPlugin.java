package emaki.jiuwu.craft.team;

import java.util.List;
import java.util.Map;

import emaki.jiuwu.craft.corelib.EmakiCoreLibPlugin;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.data.PlayerDataLease;
import emaki.jiuwu.craft.corelib.api.data.PlayerDomainRepository;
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
import emaki.jiuwu.craft.team.audit.AuditService;
import emaki.jiuwu.craft.team.audit.AuditStore;
import emaki.jiuwu.craft.team.bonus.BonusService;
import emaki.jiuwu.craft.team.bonus.CombatTracker;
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
import emaki.jiuwu.craft.team.service.WriteLeaseGate;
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
    private AuditService auditService;
    private WriteLeaseGate writeGate;
    private TaskToken syncTimer;
    private TeamService teamService;
    private TeleportService teleportService;
    private TeamChatService chatService;
    private BonusService bonusService;
    private DungeonMigrateService migrateService;
    private ContributionProviderRegistration attributeRegistration;
    private emaki.jiuwu.craft.team.gui.TeamGuiService guiService;
    private emaki.jiuwu.craft.team.integration.TeamIntegrations integrations;
    private emaki.jiuwu.craft.team.integration.TeamPlaceholderExpansion placeholderExpansion;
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
        PlayerDataLease dataLease = "database".equalsIgnoreCase(appConfig().storage().backend())
                ? EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class).getService(PlayerDataLease.class)
                : null;
        writeGate = new WriteLeaseGate(dataLease);
        auditService = new AuditService(this, messageService, this::appConfig, scheduling,
                new AuditStore(messageService, getDataFolder(), databaseRepository()));
        auditService.load();
        teamService = new TeamService(this, registry, store, this::appConfig, messageService, economy,
                scheduling, auditService, writeGate);
        teleportService = new TeleportService(this, registry, this::appConfig, messageService, scheduling,
                auditService);
        chatService = new TeamChatService(this::appConfig);
        CombatTracker combatTracker = new CombatTracker(this::appConfig);
        bonusService = new BonusService(this::appConfig, registry, combatTracker, messageService);
        getServer().getPluginManager().registerEvents(combatTracker, this);
        migrateService = new DungeonMigrateService(this, registry, this::appConfig, messageService,
                teamService::requestSave, auditService);
        OneShotMarks expMarks = new OneShotMarks();
        TeamCommandRouter router = new TeamCommandRouter(teamService, teleportService, chatService,
                messageService, this::appConfig, this::reload, this::convertStores, migrateService::migrate);
        guiService = new emaki.jiuwu.craft.team.gui.TeamGuiService(this, teamService, teleportService,
                chatService, messageService, this::appConfig);
        router.attachGui(guiService);
        registerCommand(ROOT_COMMAND, "EmakiTeam 命令", ROOT_ALIASES,
                new TeamCommandAdapter(router, "emakiteam.use"));
        getServer().getPluginManager().registerEvents(
                new ConnectionListener(teamService, teleportService, chatService, writeGate, messageService), this);
        getServer().getPluginManager().registerEvents(
                new TeamChatListener(teamService, chatService, messageService), this);
        getServer().getPluginManager().registerEvents(new WarmupListener(teleportService), this);
        getServer().getPluginManager().registerEvents(new TeamDropListener(this, bonusService, teamService), this);
        getServer().getPluginManager().registerEvents(new TeamExpListener(bonusService, expMarks), this);
        if (getServer().getPluginManager().isPluginEnabled("EmakiLevel")) {
            getServer().getPluginManager().registerEvents(new TeamLevelExpListener(bonusService, expMarks), this);
        }
        attributeRegistration = EmakiAttributeApi.extensions()
                .registerContributionProvider(this, new TeamAttributeProvider(bonusService));
        integrations = new emaki.jiuwu.craft.team.integration.TeamIntegrations(this, messageService, bonusService);
        integrations.registerAll();
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            placeholderExpansion = new emaki.jiuwu.craft.team.integration.TeamPlaceholderExpansion(
                    getPluginMeta().getVersion(), teamService, bonusService);
            placeholderExpansion.register();
        }
        bridge = new TeamApiBridge(getPluginMeta().getVersion(), teamService, teleportService);
        EmakiTeamApi.install(bridge);
        sweepTimer = scheduling.runGlobalTimer(this, () -> {
            teamService.expireSweep();
            teleportService.expireSweep();
        }, 100L, 100L);
        int syncSeconds = appConfig().storage().syncIntervalSeconds();
        if (syncSeconds > 0 && store instanceof SharedStateTeamStore sharedStore) {
            long period = syncSeconds * 20L;
            syncTimer = scheduling.runGlobalTimer(this,
                    () -> scheduling.runAsync(this, () -> sharedStore.refreshFromRemote(registry)),
                    period, period);
        }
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
        if (syncTimer != null) {
            syncTimer.cancel();
            syncTimer = null;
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
        if (placeholderExpansion != null) {
            placeholderExpansion.unregister();
            placeholderExpansion = null;
        }
        if (guiService != null) {
            guiService.shutdown();
            guiService = null;
        }
        if (teleportService != null) {
            teleportService.shutdown();
        }
        if (auditService != null) {
            auditService.flush();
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

    private PlayerDomainRepository databaseRepository() {
        if (!"database".equalsIgnoreCase(appConfig().storage().backend())) {
            return null;
        }
        return EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class).getService(PlayerDomainRepository.class);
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
