package emaki.jiuwu.craft.chat;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.chat.audit.AuditQueryService;
import emaki.jiuwu.craft.chat.audit.AuditService;
import emaki.jiuwu.craft.chat.audit.AuditSink;
import emaki.jiuwu.craft.chat.audit.AuditTableContributor;
import emaki.jiuwu.craft.chat.audit.DbAuditSink;
import emaki.jiuwu.craft.chat.audit.FileAuditSink;
import emaki.jiuwu.craft.chat.audit.RetentionCleaner;
import emaki.jiuwu.craft.chat.api.EmakiChatApi;
import emaki.jiuwu.craft.chat.apiimpl.ChatApiService;
import emaki.jiuwu.craft.chat.channel.ChannelRegistry;
import emaki.jiuwu.craft.chat.command.ChatCommandAdapter;
import emaki.jiuwu.craft.chat.command.ChatCommandRouter;
import emaki.jiuwu.craft.chat.command.MsgCommandAdapter;
import emaki.jiuwu.craft.chat.command.MsgCommandRouter;
import emaki.jiuwu.craft.chat.config.AppConfig;
import emaki.jiuwu.craft.chat.config.AppConfig.ChannelDefinition;
import emaki.jiuwu.craft.chat.filter.FilterService;
import emaki.jiuwu.craft.chat.filter.TextNormalizer;
import emaki.jiuwu.craft.chat.filter.WordListStore;
import emaki.jiuwu.craft.chat.listener.ChatListener;
import emaki.jiuwu.craft.chat.msg.MsgDispatchGuard;
import emaki.jiuwu.craft.chat.msg.MsgService;
import emaki.jiuwu.craft.chat.msg.PlayerMsgStateStore;
import emaki.jiuwu.craft.chat.mute.MuteService;
import emaki.jiuwu.craft.chat.mute.MuteStore;
import emaki.jiuwu.craft.chat.notify.AlertService;
import emaki.jiuwu.craft.chat.notify.MentionService;
import emaki.jiuwu.craft.chat.papi.ChatPlaceholderExpansion;
import emaki.jiuwu.craft.chat.routing.RoutingEngine;
import emaki.jiuwu.craft.chat.state.PlayerChannelStateStore;
import emaki.jiuwu.craft.corelib.EmakiCoreLibPlugin;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.data.PlayerDomainRepository;
import emaki.jiuwu.craft.corelib.api.data.ReadonlyQuery;
import emaki.jiuwu.craft.corelib.api.data.SchemaDialect;
import emaki.jiuwu.craft.corelib.api.data.SchemaMigrations;
import emaki.jiuwu.craft.corelib.api.data.TableWriter;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.debug.DebugCommand;
import emaki.jiuwu.craft.corelib.api.text.ConsoleOutputs;
import emaki.jiuwu.craft.corelib.debug.DebugLogger;
import emaki.jiuwu.craft.corelib.loader.LanguageLoader;
import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.corelib.plugin.AbstractConfigurableEmakiPlugin;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.corelib.text.LogMessages;
import emaki.jiuwu.craft.corelib.text.LogMessagesProvider;
import emaki.jiuwu.craft.corelib.yaml.YamlConfigLoader;

public class EmakiChatPlugin extends AbstractConfigurableEmakiPlugin<AppConfig> implements LogMessagesProvider {

    private static final String CORELIB_PLUGIN_NAME = "EmakiCoreLib";
    private static final String ROOT_COMMAND = "emakichat";
    private static final List<String> ROOT_ALIASES = List.of("echat");
    private static final String DEFAULT_PREFIX =
            "<gray>[ <gradient:#2DD4BF:#34D399>EmakiChat</gradient> ]</gray>";

    private static final String STARTUP_ASCII = """
 ______  __    __  ______  __  __   __  ______  __  __  ______  ______
/\\  ___\\/\\ "-./  \\/\\  __ \\/\\ \\/ /  /\\ \\/\\  ___\\/\\ \\_\\ \\/\\  __ \\/\\__  _\\
\\ \\  __\\\\ \\ \\-./\\ \\ \\  __ \\ \\  _"-.\\ \\ \\ \\ \\___\\ \\  __ \\ \\  __ \\/_/\\ \\/
 \\ \\_____\\ \\_\\ \\ \\_\\ \\_\\ \\_\\ \\_\\ \\_\\\\ \\_\\ \\_____\\ \\_\\ \\_\\ \\_\\ \\_\\ \\ \\_\\
  \\/_____/\\/_/  \\/_/\\/_/\\/_/\\/_/\\/_/ \\/_/\\/_____/\\/_/\\/_/\\/_/\\/_/  \\/_/
""";
    private static final int STARTUP_ASCII_START_COLOR = 0x2DD4BF;
    private static final int STARTUP_ASCII_END_COLOR = 0x34D399;

    private LanguageLoader languageLoader;
    private MessageService messageService;
    private DebugCommand debugCommand;
    private YamlConfigLoader<AppConfig> appConfigLoader;
    private EmakiScheduling scheduling;
    private PlayerChannelStateStore stateStore;
    private ChannelRegistry registry;
    private AuditService auditService;
    private AuditSink auditSink;
    private MuteService muteService;
    private FilterService filterService;
    private MsgService msgService;
    private MsgDispatchGuard msgDispatchGuard;
    private ChatApiService chatApiService;
    private ChatService chatService;
    private boolean coreLibServiceWarningShown;
    private ChatPlaceholderExpansion placeholderExpansion;
    private AlertService alertService;
    private RetentionCleaner retentionCleaner;
    private AuditQueryService auditQueryService;
    private final List<TaskToken> cleanerTasks = new java.util.ArrayList<>();
    private TaskToken muteSweepTask;
    private TaskToken queuePumpTask;

    public EmakiChatPlugin() {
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

    @Override
    public void onEnable() {
        ConsoleOutputs.sendGradientAscii(this, STARTUP_ASCII, STARTUP_ASCII_START_COLOR, STARTUP_ASCII_END_COLOR);
        languageLoader = new LanguageLoader(this);
        languageLoader.load();
        messageService = new MessageService(this, languageLoader, DEFAULT_PREFIX, true);
        setDebugLogger(new DebugLogger(this, languageLoader));
        Plugin coreLib = getServer().getPluginManager().getPlugin(CORELIB_PLUGIN_NAME);
        if (coreLib == null || !coreLib.isEnabled()) {
            messageService.severe(LogTag.STARTUP, "console.corelib_missing", Map.of());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        debugLogger().setFallbackLoader(EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class).languageLoader());
        debugCommand = new DebugCommand(debugLogger(), Set.of("chat"), getName());
        messageService.info(LogTag.STARTUP, "console.plugin_starting", Map.of());
        appConfigLoader = new YamlConfigLoader<>(this, "config.yml", "config.yml",
                AppConfig::defaults, AppConfig::parse, "console.loader_config_load_error", "version");
        appConfigLoader.load();
        reportConfigIssues();
        scheduling = EmakiCoreLibApi.scheduling();

        registry = new ChannelRegistry(getDataFolder(), appConfig().channels());
        List<String> channelIssues = registry.load();
        if (!channelIssues.isEmpty()) {
            messageService.severe(LogTag.CONFIG, "console.channel_issues_header", Map.of("count", channelIssues.size()));
            for (String issue : channelIssues) {
                messageService.severe(LogTag.CONFIG, "console.config_issue", Map.of("detail", issue));
            }
            messageService.severe(LogTag.CONFIG, "console.channel_reject", Map.of());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        PlayerDomainRepository repository = playerDomainRepository();
        String defaultChannel = defaultChannelId();
        stateStore = new PlayerChannelStateStore(repository, defaultChannel);

        List<String> retentionViolations = appConfig().retentionViolations();
        if (!retentionViolations.isEmpty()) {
            for (String violation : retentionViolations) {
                messageService.severe(LogTag.CONFIG, "console.config_issue", Map.of("detail", violation));
            }
            messageService.severe(LogTag.CONFIG, "console.retention_reject", Map.of());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        TableWriter tableWriter = coreLibService(TableWriter.class);
        SchemaDialect schemaDialect = coreLibService(SchemaDialect.class);
        SchemaMigrations schemaMigrations = coreLibService(SchemaMigrations.class);
        ReadonlyQuery readonlyQuery = coreLibService(ReadonlyQuery.class);
        java.util.function.Consumer<String> auditNotice = detail -> messageService.warning(
                LogTag.CONFIG, "console.audit_flush_error",
                Map.of("pending", String.valueOf(auditSink.pendingCount()), "error", detail));
        if (tableWriter != null && schemaDialect != null && schemaMigrations != null) {
            schemaMigrations.register(new AuditTableContributor());
            auditSink = new DbAuditSink(tableWriter, schemaDialect, appConfig().audit().bufferCapacity(),
                    appConfig().audit().flushIntervalMs(), appConfig().audit().batchSize(), auditNotice);
            messageService.info(LogTag.STARTUP, "console.audit_db_ready", Map.of(
                    "tables", String.valueOf(AuditTableContributor.TABLES.size())));
        } else {
            auditSink = new FileAuditSink(new java.io.File(getDataFolder(), "audit").toPath(),
                    appConfig().audit().bufferCapacity(), appConfig().audit().flushIntervalMs(),
                    appConfig().audit().batchSize(), auditNotice);
            messageService.info(LogTag.STARTUP, "console.audit_file_fallback", Map.of());
        }
        startAuditSink();
        auditService = new AuditService(auditSink);
        seedAuditSequence(readonlyQuery);
        messageService.info(LogTag.STARTUP, "console.audit_ready", Map.of(
                "capacity", String.valueOf(appConfig().audit().bufferCapacity()),
                "flush", String.valueOf(appConfig().audit().flushIntervalMs())));

        if (tableWriter != null && readonlyQuery != null) {
            retentionCleaner = new RetentionCleaner(readonlyQuery, tableWriter, auditService, this::appConfig);
            long cleanTicks = 3600 * 20L;
            for (int layer = 1; layer <= 4; layer++) {
                final int tableLayer = layer;
                cleanerTasks.add(scheduling.runGlobalTimer(this,
                        () -> retentionCleaner.cleanLayer("l" + tableLayer, tableLayer),
                        cleanTicks, cleanTicks));
            }
            auditQueryService = new AuditQueryService(readonlyQuery);
            messageService.info(LogTag.STARTUP, "console.cleaners_started", Map.of());
        }

        alertService = new AlertService(messageService);
        alertService.start();

        MuteStore muteStore = new MuteStore(repository, getDataFolder());
        muteStore.loadAll();
        messageService.info(LogTag.STARTUP,
                muteStore.databaseBacked() ? "console.mute_store_ready" : "console.mute_store_degraded", Map.of());
        muteService = new MuteService(muteStore, auditService, messageService, this::appConfig);

        WordListStore wordListStore = new WordListStore(getDataFolder(), appConfig().filter().wordlistPath());
        releaseDefaultWordlist(wordListStore);
        filterService = new FilterService(wordListStore,
                new TextNormalizer(appConfig().filter().normalize()), muteService,
                auditService, messageService, this::appConfig, alertService);
        scheduling.runAsync(this, () -> {
            List<String> wordlistIssues = filterService.reload();
            messageService.info(LogTag.STARTUP, "console.wordlist_loaded", Map.of(
                    "count", String.valueOf(filterService.termCount()),
                    "whitelist", String.valueOf(appConfig().filter().whitelist().size())));
            if (!wordlistIssues.isEmpty()) {
                messageService.warning(LogTag.CONFIG, "console.wordlist_issues_header",
                        Map.of("count", wordlistIssues.size()));
                for (String issue : wordlistIssues) {
                    messageService.warning(LogTag.CONFIG, "console.config_issue", Map.of("detail", issue));
                }
            }
        });

        MentionService mentionService = new MentionService(messageService, this::appConfig);
        long sweepTicks = Math.max(1, appConfig().mute().expireScanSeconds()) * 20L;
        muteSweepTask = scheduling.runGlobalTimer(this, muteService::sweepExpired, sweepTicks, sweepTicks);

        PlayerMsgStateStore msgStore = new PlayerMsgStateStore(repository);
        msgService = new MsgService(msgStore, filterService, auditService, messageService, this::appConfig);

        chatApiService = new ChatApiService(registry, stateStore, scheduling, this);
        RoutingEngine routing = new RoutingEngine(stateStore, messageService, chatApiService.tags());
        routing.attachApiService(chatApiService);
        EmakiChatApi.install(chatApiService);
        queuePumpTask = scheduling.runGlobalTimer(this, () -> chatApiService.pumpQueues(routing), 20L, 20L);
        chatService = new ChatService(registry, stateStore, routing, messageService, this::appConfig,
                muteService, filterService, mentionService, auditService);

        getServer().getPluginManager().registerEvents(new ChatListener(chatService, stateStore, msgService, msgStore), this);
        ChatCommandRouter router = new ChatCommandRouter(chatService, registry, muteService, filterService,
                msgService, auditService, auditQueryService, messageService, this::reload,
                getPluginMeta().getVersion(), this, debugCommand);
        router.attachApiService(chatApiService);
        registerCommand(ROOT_COMMAND, "EmakiChat 命令", ROOT_ALIASES,
                new ChatCommandAdapter(router, "emakichat.use"));

        reportCommandConflicts();
        MsgCommandRouter msgRouter = new MsgCommandRouter(msgService, messageService);
        for (String name : List.of("msg", "tell", "w")) {
            registerCommand(name, "EmakiChat 私聊", List.of(),
                    new MsgCommandAdapter(msgRouter, MsgCommandAdapter.Mode.SEND, "emakichat.msg"));
        }
        registerCommand("r", "EmakiChat 私聊回复", List.of(),
                new MsgCommandAdapter(msgRouter, MsgCommandAdapter.Mode.REPLY, "emakichat.msg.reply"));
        messageService.info(LogTag.STARTUP, "console.commands_registered", Map.of());

        msgDispatchGuard = new MsgDispatchGuard(msgService, this::appConfig);
        msgDispatchGuard.install();
        registerPlaceholderExpansion();

        messageService.info(LogTag.SCHEDULER, "console.scheduling_wired", Map.of());
        messageService.info(LogTag.STARTUP, "console.started", Map.of("channels", registry.snapshot().size()));
        messageService.info(LogTag.STARTUP, "console.plugin_started", Map.of());
    }

    private void reportCommandConflicts() {
        org.bukkit.command.CommandMap commandMap = getServer().getCommandMap();
        for (String name : List.of("msg", "tell", "w", "r")) {
            org.bukkit.command.Command existing = commandMap.getCommand(name);
            if (existing == null) {
                continue;
            }
            String owner = existing instanceof org.bukkit.command.PluginCommand pluginCommand
                    ? pluginCommand.getPlugin().getName()
                    : existing.getClass().getSimpleName();
            if (getPluginMeta().getName().equals(owner)) {
                continue;
            }
            messageService.warning(LogTag.STARTUP, "console.command_conflict",
                    Map.of("command", name, "owner", owner));
        }
    }

    private void releaseDefaultWordlist(WordListStore wordListStore) {
        if (wordListStore.file().isFile()) {
            return;
        }
        String path = appConfig().filter().wordlistPath().replace('\\', '/');
        try {
            saveResource(path, false);
            messageService.info(LogTag.STARTUP, "console.wordlist_released", Map.of("path", path));
        } catch (IllegalArgumentException exception) {
            messageService.warning(LogTag.CONFIG, "console.config_issue",
                    Map.of("detail", "词表 " + path + " 不是内置资源, 跳过释放 (空词表启动)"));
        }
    }

    private PlayerDomainRepository playerDomainRepository() {
        return coreLibService(PlayerDomainRepository.class);
    }

    private <T> T coreLibService(Class<T> type) {
        try {
            return EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class).getService(type);
        } catch (IllegalStateException exception) {
            if (!coreLibServiceWarningShown && messageService != null) {
                coreLibServiceWarningShown = true;
                messageService.warning(LogTag.CONFIG, "console.config_issue", Map.of(
                        "detail", "核心服务不可用: " + type.getSimpleName()));
            }
            return null;
        }
    }

    private void startAuditSink() {
        if (auditSink instanceof DbAuditSink dbSink) {
            dbSink.start();
        } else if (auditSink instanceof FileAuditSink fileSink) {
            fileSink.start();
        }
    }

    private void seedAuditSequence(ReadonlyQuery readonlyQuery) {
        if (readonlyQuery == null) {
            return;
        }
        long maxId = 0;
        for (String table : AuditTableContributor.TABLES) {
            try {
                for (Map<String, Object> row : readonlyQuery.query("SELECT MAX(id) AS m FROM " + table)) {
                    Object value = row.get("m");
                    if (value instanceof Number number) {
                        maxId = Math.max(maxId, number.longValue());
                    }
                }
            } catch (RuntimeException exception) {
            }
        }
        auditService.seed(maxId);
    }

    private String defaultChannelId() {
        for (ChannelDefinition channel : appConfig().channels().values()) {
            if (channel.isDefault()) {
                return channel.id();
            }
        }
        return "global";
    }

    private void reportConfigIssues() {
        List<String> issues = appConfig().issues();
        if (issues.isEmpty()) {
            return;
        }
        messageService.warning(LogTag.CONFIG, "console.config_issues_header", Map.of("count", issues.size()));
        for (String issue : issues) {
            messageService.warning(LogTag.CONFIG, "console.config_issue", Map.of("detail", issue));
        }
    }

    private void registerPlaceholderExpansion() {
        if (placeholderExpansion != null || !getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            return;
        }
        placeholderExpansion = new ChatPlaceholderExpansion(this);
        placeholderExpansion.register();
        messageService.info(LogTag.INTEGRATION, "console.papi_registered");
    }

    private void unregisterPlaceholderExpansion() {
        if (placeholderExpansion == null) {
            return;
        }
        placeholderExpansion.unregister();
        placeholderExpansion = null;
    }

    public ChatService chatService() {
        return chatService;
    }

    public ChannelRegistry channelRegistry() {
        return registry;
    }

    public PlayerChannelStateStore channelStateStore() {
        return stateStore;
    }

    public MuteService muteService() {
        return muteService;
    }

    public DebugCommand debugCommand() {
        return debugCommand;
    }

    private void reload() {
        appConfigLoader.load();
        languageLoader.load();
        if (registry != null) {
            registry.load();
        }
        if (filterService != null) {
            scheduling.runAsync(this, filterService::reload);
        }
    }

    @Override
    public void onDisable() {
        EmakiChatApi.uninstall(chatApiService);
        chatApiService = null;
        debugCommand = null;
        unregisterPlaceholderExpansion();
        chatService = null;
        if (queuePumpTask != null) {
            queuePumpTask.cancel();
            queuePumpTask = null;
        }
        if (muteSweepTask != null) {
            muteSweepTask.cancel();
            muteSweepTask = null;
        }
        for (TaskToken task : cleanerTasks) {
            task.cancel();
        }
        cleanerTasks.clear();
        if (msgDispatchGuard != null) {
            msgDispatchGuard.close();
            msgDispatchGuard = null;
        }
        if (alertService != null) {
            alertService.close();
            alertService = null;
        }
        if (auditService != null) {
            auditService.flush();
            auditService.close();
        }
        if (messageService != null) {
            messageService.info(LogTag.SHUTDOWN, "console.plugin_stopping", Map.of());
            messageService.info(LogTag.SHUTDOWN, "console.plugin_stopped", Map.of());
        }
    }
}
