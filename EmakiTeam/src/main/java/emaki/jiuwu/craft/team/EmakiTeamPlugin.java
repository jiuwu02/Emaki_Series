package emaki.jiuwu.craft.team;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import emaki.jiuwu.craft.chat.api.EmakiChatApi;
import emaki.jiuwu.craft.chat.api.session.ChatScope;
import emaki.jiuwu.craft.corelib.EmakiCoreLibPlugin;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.data.PlayerDataLease;
import emaki.jiuwu.craft.corelib.api.data.PlayerDomainRepository;
import emaki.jiuwu.craft.corelib.api.data.SharedStateRepository;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.debug.DebugLogger;
import emaki.jiuwu.craft.corelib.debug.DebugCommand;
import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.corelib.log.LogTags;
import emaki.jiuwu.craft.corelib.text.LogMessages;
import emaki.jiuwu.craft.corelib.text.LogMessagesProvider;
import emaki.jiuwu.craft.corelib.economy.EconomyManager;
import emaki.jiuwu.craft.corelib.loader.LanguageLoader;
import emaki.jiuwu.craft.corelib.plugin.AbstractConfigurableEmakiPlugin;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.corelib.api.text.ConsoleOutputs;
import emaki.jiuwu.craft.corelib.config.precheck.ConfigPrecheckLifecycleSupport;
import emaki.jiuwu.craft.corelib.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.team.api.EmakiTeamApi;
import emaki.jiuwu.craft.team.apiimpl.TeamApiBridge;
import emaki.jiuwu.craft.team.config.TeamConfigPrecheckContributor;
import emaki.jiuwu.craft.team.log.TeamLogTag;
import emaki.jiuwu.craft.team.audit.AuditService;
import emaki.jiuwu.craft.team.audit.AuditStore;
import emaki.jiuwu.craft.team.bonus.BonusService;
import emaki.jiuwu.craft.team.bonus.CombatTracker;
import emaki.jiuwu.craft.team.bonus.OneShotMarks;
import emaki.jiuwu.craft.team.bonus.TeamDropListener;
import emaki.jiuwu.craft.team.bonus.TeamExpListener;
import emaki.jiuwu.craft.team.bonus.TeamLevelExpListener;
import emaki.jiuwu.craft.team.command.TeamCommandAdapter;
import emaki.jiuwu.craft.team.command.TeamCommandRouter;
import emaki.jiuwu.craft.team.config.AppConfig;
import emaki.jiuwu.craft.team.integration.TeamAttributeRegistrar;
import emaki.jiuwu.craft.team.listener.ConnectionListener;
import emaki.jiuwu.craft.team.listener.TeamChatListener;
import emaki.jiuwu.craft.team.listener.WarmupListener;
import emaki.jiuwu.craft.team.domain.TeamMember;
import emaki.jiuwu.craft.team.domain.TeamRecord;
import emaki.jiuwu.craft.team.registry.TeamRegistry;
import emaki.jiuwu.craft.team.service.RenameInputService;
import emaki.jiuwu.craft.team.chat.TeamChatBackend;
import emaki.jiuwu.craft.team.chat.TeamChatBackendRegistry;
import emaki.jiuwu.craft.team.chat.TeamChatSessionListener;
import emaki.jiuwu.craft.team.chat.TeamChatSessionSync;
import emaki.jiuwu.craft.team.service.TeamChatService;
import emaki.jiuwu.craft.team.service.TeamService;
import emaki.jiuwu.craft.team.service.TeleportService;
import emaki.jiuwu.craft.team.service.WriteLeaseGate;
import emaki.jiuwu.craft.team.storage.SharedStateTeamStore;
import emaki.jiuwu.craft.team.storage.StoreConverter;
import emaki.jiuwu.craft.team.storage.TeamStore;
import emaki.jiuwu.craft.team.storage.YamlTeamStore;

public class EmakiTeamPlugin extends AbstractConfigurableEmakiPlugin<AppConfig> implements LogMessagesProvider {

    private static final String ROOT_COMMAND = "eteam";
    private static final Set<String> DEBUG_MODULES = Set.of("team");
    private static final List<String> ROOT_ALIASES = List.of("et");
    private static final String DEFAULT_PREFIX =
            "<gray>[ <gradient:#64748B:#E2E8F0>EmakiTeam</gradient> ]</gray>";
    private static final String STARTUP_ASCII = """
             ______  __    __  ______  __  __   __  ______  ______  ______  __    __
            /\\  ___\\/\\ "-./  \\/\\  __ \\/\\ \\/ /  /\\ \\/\\__  _\\/\\  ___\\/\\  __ \\/\\ "-./  \\
            \\ \\  __\\\\ \\ \\-./\\ \\ \\  __ \\ \\  _"-.\\ \\ \\/_/\\ \\/\\ \\  __\\\\ \\  __ \\ \\ \\-./\\ \\
             \\ \\_____\\ \\_\\ \\ \\_\\ \\_\\ \\_\\ \\_\\ \\_\\\\ \\_\\ \\ \\_\\ \\ \\_____\\ \\_\\ \\_\\ \\_\\ \\ \\_\\
              \\/_____/\\/_/  \\/_/\\/_/\\/_/\\/_/\\/_/ \\/_/  \\/_/  \\/_____/\\/_/\\/_/\\/_/  \\/_/
            """;
    private static final int STARTUP_ASCII_START_COLOR = 0x64748B;
    private static final int STARTUP_ASCII_END_COLOR = 0xE2E8F0;

    private LanguageLoader languageLoader;
    private MessageService messageService;
    private DebugCommand debugCommand;
    private YamlConfigLoader<AppConfig> appConfigLoader;
    private TeamRegistry registry;
    private volatile TeamStore store;
    private AuditService auditService;
    private WriteLeaseGate writeGate;
    private TaskToken syncTimer;
    private TeamService teamService;
    private TeleportService teleportService;
    private TeamChatService chatService;
    private TeamChatBackend chatBackend;
    private TeamChatSessionSync chatSessionSync;
    private RenameInputService renameInputs;
    private BonusService bonusService;
    private TeamAttributeRegistrar attributeRegistrar;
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
    public LogMessages messageService() {
        return messageService;
    }

    private void registerConfigPrecheckContributor() {
        ConfigPrecheckLifecycleSupport.register(new TeamConfigPrecheckContributor(this));
    }

    @Override
    public void onEnable() {
        ConsoleOutputs.sendGradientAscii(this, STARTUP_ASCII, STARTUP_ASCII_START_COLOR, STARTUP_ASCII_END_COLOR);
        LogTags.registerTags(this, TeamLogTag.values());
        languageLoader = new LanguageLoader(this);
        languageLoader.load();
        messageService = new MessageService(this, languageLoader, DEFAULT_PREFIX, true);
        setDebugLogger(new DebugLogger(this, languageLoader));
        debugLogger().setFallbackLoader(EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class).languageLoader());
        debugCommand = new DebugCommand(debugLogger(), DEBUG_MODULES, getName());
        messageService.info(LogTag.STARTUP, "console.plugin_starting");
        registerConfigPrecheckContributor();
        appConfigLoader = new YamlConfigLoader<>(this, "config.yml", "config.yml",
                AppConfig::defaults, AppConfig::parse, "console.loader_config_load_error", "version");
        appConfigLoader.load();
        registry = new TeamRegistry();
        store = createStore();
        store.loadInto(registry);
        debugLogger().log("team", (UUID) null, "store_loaded", Map.of("backend", store.backendId(),
                "teams", String.valueOf(registry.teams().size())));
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
                scheduling, auditService, writeGate, debugLogger());
        teleportService = new TeleportService(this, registry, this::appConfig, messageService, scheduling,
                auditService, debugLogger());
        renameInputs = new RenameInputService(this, teamService, messageService, scheduling, debugLogger());
        chatService = new TeamChatService(this::appConfig);
        chatSessionSync = new TeamChatSessionSync(appConfig().integration().chatSessionId());
        String chatBackendId = TeamChatBackendRegistry.normalize(appConfig().integration().resolvedChatPlugin());
        chatBackend = TeamChatBackendRegistry.create(chatBackendId, chatSessionSync,
                appConfig().integration().chatSessionId(), messageService);
        CombatTracker combatTracker = new CombatTracker(this::appConfig);
        bonusService = new BonusService(this::appConfig, registry, combatTracker, messageService);
        getServer().getPluginManager().registerEvents(combatTracker, this);
        OneShotMarks expMarks = new OneShotMarks();
        TeamCommandRouter router = new TeamCommandRouter(teamService, teleportService, chatService,
                messageService, this::appConfig, this::reload, this::convertStores, renameInputs, debugCommand);
        guiService = new emaki.jiuwu.craft.team.gui.TeamGuiService(this, teamService, teleportService,
                chatService, messageService, this::appConfig, renameInputs);
        router.attachGui(guiService);
        registerCommand(ROOT_COMMAND, "EmakiTeam 命令", ROOT_ALIASES,
                new TeamCommandAdapter(router, "emakiteam.use"));
        getServer().getPluginManager().registerEvents(
                new ConnectionListener(teamService, teleportService, chatService, writeGate, messageService), this);
        getServer().getPluginManager().registerEvents(
                new TeamChatListener(teamService, chatService, messageService, debugLogger(), renameInputs,
                        chatBackend), this);
        getServer().getPluginManager().registerEvents(new TeamChatSessionListener(chatSessionSync), this);
        getServer().getPluginManager().registerEvents(new WarmupListener(teleportService), this);
        getServer().getPluginManager().registerEvents(new TeamDropListener(this, bonusService, teamService), this);
        getServer().getPluginManager().registerEvents(new TeamExpListener(bonusService, expMarks), this);
        if (getServer().getPluginManager().isPluginEnabled("EmakiLevel")) {
            getServer().getPluginManager().registerEvents(new TeamLevelExpListener(bonusService, expMarks), this);
        }
        attributeRegistrar = new TeamAttributeRegistrar(this, bonusService, messageService);
        attributeRegistrar.register();
        integrations = new emaki.jiuwu.craft.team.integration.TeamIntegrations(this, messageService, bonusService);
        integrations.registerAll();
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            placeholderExpansion = new emaki.jiuwu.craft.team.integration.TeamPlaceholderExpansion(
                    getPluginMeta().getVersion(), teamService, bonusService, this::appConfig);
            placeholderExpansion.register();
        }
        bridge = new TeamApiBridge(getPluginMeta().getVersion(), teamService, teleportService);
        EmakiTeamApi.install(bridge);
        registerExistingTeamSessions();
        sweepTimer = scheduling.runGlobalTimer(this, () -> {
            teamService.expireSweep();
            teleportService.expireSweep();
            renameInputs.expireSweep();
        }, 100L, 100L);
        int syncSeconds = appConfig().storage().syncIntervalSeconds();
        if (syncSeconds > 0 && store instanceof SharedStateTeamStore sharedStore) {
            long period = syncSeconds * 20L;
            syncTimer = scheduling.runGlobalTimer(this,
                    () -> scheduling.runAsync(this, () -> sharedStore.refreshFromRemote(registry)),
                    period, period);
        }
        messageService.info(TeamLogTag.TEAM, "console.started",
                Map.of("backend", store.backendId(), "teams", registry.teams().size()));
        messageService.info(LogTag.STARTUP, "console.plugin_started");
    }

    private void registerExistingTeamSessions() {
        if (chatSessionSync == null || !chatSessionSync.available()) {
            return;
        }
        for (var team : registry.teams()) {
            String chatId = chatSessionSync.chatIdOf(team.id());
            EmakiChatApi.sessions().register(chatId, team.name(),
                    ChatScope.members());
            EmakiChatApi.sessions().setMembers(chatId, memberIdsOf(team));
            chatSessionSync.rememberRegistered(chatId);
        }
    }

    private void unregisterTeamSessions() {
        if (chatSessionSync == null || !chatSessionSync.available()) {
            return;
        }
        for (String chatId : chatSessionSync.registeredChatIds()) {
            EmakiChatApi.sessions().unregister(chatId);
        }
        chatSessionSync.clearRegistered();
    }

    private static Set<UUID> memberIdsOf(TeamRecord team) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (TeamMember member : team.members()) {
            ids.add(member.playerId());
        }
        return ids;
    }

    @Override
    public void onDisable() {
        if (messageService != null) {
            messageService.info(LogTag.SHUTDOWN, "console.plugin_stopping");
        }
        if (sweepTimer != null) {
            sweepTimer.cancel();
            sweepTimer = null;
        }
        if (syncTimer != null) {
            syncTimer.cancel();
            syncTimer = null;
        }
        unregisterTeamSessions();
        if (chatBackend != null) {
            chatBackend.close();
            chatBackend = null;
        }
        if (attributeRegistrar != null) {
            attributeRegistrar.unregister();
            attributeRegistrar = null;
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
        if (messageService != null) {
            messageService.info(LogTag.SHUTDOWN, "console.plugin_stopped");
        }
        debugCommand = null;
        setDebugLogger(null);
    }

    private TeamStore createStore() {
        if ("database".equalsIgnoreCase(appConfig().storage().backend())) {
            TeamStore database = databaseStore();
            if (database != null) {
                return database;
            }
            messageService.warning(LogTag.PERSISTENCE, "console.database_unavailable", Map.of());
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
        messageService.info(LogTag.RELOAD, "console.reloaded", Map.of());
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
