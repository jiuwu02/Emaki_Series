package emaki.jiuwu.craft.chat;

import java.util.List;
import java.util.Map;

import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.chat.channel.ChannelRegistry;
import emaki.jiuwu.craft.chat.command.ChatCommandAdapter;
import emaki.jiuwu.craft.chat.command.ChatCommandRouter;
import emaki.jiuwu.craft.chat.config.AppConfig;
import emaki.jiuwu.craft.chat.config.AppConfig.ChannelDefinition;
import emaki.jiuwu.craft.chat.listener.ChatListener;
import emaki.jiuwu.craft.chat.routing.EmakiTeamTeamLookup;
import emaki.jiuwu.craft.chat.routing.RoutingEngine;
import emaki.jiuwu.craft.chat.routing.TeamLookup;
import emaki.jiuwu.craft.chat.state.PlayerChannelStateStore;
import emaki.jiuwu.craft.corelib.EmakiCoreLibPlugin;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.data.PlayerDomainRepository;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.debug.DebugLogger;
import emaki.jiuwu.craft.corelib.loader.LanguageLoader;
import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.corelib.plugin.AbstractConfigurableEmakiPlugin;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.corelib.text.LogMessages;
import emaki.jiuwu.craft.corelib.text.LogMessagesProvider;
import emaki.jiuwu.craft.corelib.yaml.YamlConfigLoader;

/**
 * EmakiChat 聊天治理模块主类。
 *
 * <p>M0：CoreLib 依赖守卫、调度与配置接线。M1：频道注册表、五类路由引擎、频道切换、
 * 聊天接管与 channel 命令组，玩家频道状态落 CoreLib 数据库。</p>
 */
public class EmakiChatPlugin extends AbstractConfigurableEmakiPlugin<AppConfig> implements LogMessagesProvider {

    private static final String CORELIB_PLUGIN_NAME = "EmakiCoreLib";
    private static final String ROOT_COMMAND = "emakichat";
    private static final List<String> ROOT_ALIASES = List.of("echat");
    private static final String DEFAULT_PREFIX =
            "<gray>[ <gradient:#2DD4BF:#34D399>EmakiChat</gradient> ]</gray>";

    private LanguageLoader languageLoader;
    private MessageService messageService;
    private YamlConfigLoader<AppConfig> appConfigLoader;
    private EmakiScheduling scheduling;
    private PlayerChannelStateStore stateStore;
    private ChannelRegistry registry;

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
        languageLoader = new LanguageLoader(this);
        languageLoader.load();
        messageService = new MessageService(this, languageLoader, DEFAULT_PREFIX, true);
        setDebugLogger(new DebugLogger(this, languageLoader));
        // M0-A2: 核心依赖守卫
        Plugin coreLib = getServer().getPluginManager().getPlugin(CORELIB_PLUGIN_NAME);
        if (coreLib == null || !coreLib.isEnabled()) {
            messageService.severe(LogTag.STARTUP, "console.corelib_missing", Map.of());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        messageService.info(LogTag.STARTUP, "console.plugin_starting", Map.of());
        appConfigLoader = new YamlConfigLoader<>(this, "config.yml", "config.yml",
                AppConfig::defaults, AppConfig::parse, "console.loader_config_load_error", "version");
        appConfigLoader.load();
        reportConfigIssues();
        scheduling = EmakiCoreLibApi.scheduling();

        // M1: 频道注册表（FR-01 全错误校验 + channels.yml 持久化）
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

        // M1: 玩家频道状态（落 CoreLib DB）
        PlayerDomainRepository repository = playerDomainRepository();
        String defaultChannel = defaultChannelId();
        stateStore = new PlayerChannelStateStore(repository, defaultChannel);

        // M1: 路由 + 聊天服务 + 队伍查找
        TeamLookup teamLookup = getServer().getPluginManager().isPluginEnabled("EmakiTeam")
                ? new EmakiTeamTeamLookup()
                : TeamLookup.NOOP;
        RoutingEngine routing = new RoutingEngine(stateStore, teamLookup, messageService);
        ChatService chatService = new ChatService(registry, stateStore, routing, messageService, this::appConfig);

        // M1: 聊天接管 + 命令组
        getServer().getPluginManager().registerEvents(new ChatListener(chatService, stateStore), this);
        ChatCommandRouter router = new ChatCommandRouter(chatService, registry, messageService, this::reload,
                getPluginMeta().getVersion());
        registerCommand(ROOT_COMMAND, "EmakiChat 命令", ROOT_ALIASES,
                new ChatCommandAdapter(router, "emakichat.use"));

        messageService.info(LogTag.SCHEDULER, "console.scheduling_wired", Map.of());
        messageService.info(LogTag.STARTUP, "console.started", Map.of("channels", registry.snapshot().size()));
        messageService.info(LogTag.STARTUP, "console.plugin_started", Map.of());
    }

    private PlayerDomainRepository playerDomainRepository() {
        try {
            return EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class).getService(PlayerDomainRepository.class);
        } catch (Throwable ignored) {
            return null;
        }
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

    private void reload() {
        appConfigLoader.load();
        languageLoader.load();
        if (registry != null) {
            registry.load();
        }
    }

    @Override
    public void onDisable() {
        if (messageService != null) {
            messageService.info(LogTag.SHUTDOWN, "console.plugin_stopping", Map.of());
            messageService.info(LogTag.SHUTDOWN, "console.plugin_stopped", Map.of());
        }
    }
}
