package emaki.jiuwu.craft.chat;

import java.util.List;
import java.util.Map;

import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.chat.config.AppConfig;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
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
 * EmakiChat 聊天治理模块主类 (M0 骨架)。
 *
 * <p>M0 只建立可加载的插件骨架: 完成 CoreLib 依赖守卫、调度与配置能力接线、最小配置加载
 * 与全量配置校验问题上报。频道路由、禁言、违禁词、私聊等治理能力在后续里程碑落位。</p>
 */
public class EmakiChatPlugin extends AbstractConfigurableEmakiPlugin<AppConfig> implements LogMessagesProvider {

    private static final String CORELIB_PLUGIN_NAME = "EmakiCoreLib";
    private static final String DEFAULT_PREFIX =
            "<gray>[ <gradient:#2DD4BF:#34D399>EmakiChat</gradient> ]</gray>";

    private LanguageLoader languageLoader;
    private MessageService messageService;
    private YamlConfigLoader<AppConfig> appConfigLoader;
    private EmakiScheduling scheduling;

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
        // M0-A2: 核心依赖守卫。paper-plugin.yml 的 required:true 已在加载边界拦截「CoreLib 缺失」,
        // 这里再兜一层「CoreLib 在场但未启用」的边界情形, 给出明确提示并拒绝启用。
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
        messageService.info(LogTag.SCHEDULER, "console.scheduling_wired", Map.of());
        messageService.info(LogTag.STARTUP, "console.plugin_started", Map.of());
    }

    /**
     * M0-A4: 一次性列出配置校验发现的全部问题, 而非只报首个。
     *
     * <p>按既定策略仅记录、不干预启动: 非法字段已在解析时回退默认值, 插件照常可用。</p>
     */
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

    @Override
    public void onDisable() {
        if (messageService != null) {
            messageService.info(LogTag.SHUTDOWN, "console.plugin_stopping", Map.of());
            messageService.info(LogTag.SHUTDOWN, "console.plugin_stopped", Map.of());
        }
    }
}
