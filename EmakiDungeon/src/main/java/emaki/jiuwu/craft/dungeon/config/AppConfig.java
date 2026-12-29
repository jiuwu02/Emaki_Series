package emaki.jiuwu.craft.dungeon.config;

import java.util.List;
import java.util.Map;

import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.dungeon.random.config.RandomConfig;
import java.util.ArrayList;
import java.util.LinkedHashMap;

public record AppConfig(
        String language,
        String version,
        boolean debugEnabled,
        int debugRetentionDays,
        int maxInstances,
        String commandsMode,
        List<String> commandsRules,
        List<String> escapeBlacklist,
        int partyMaxSize,
        String partyInviteMode,
        String teamPlugin,
        String chatPlugin,
        String chatAdapterSessionId,
        boolean teamAdapterListenLifecycle,
        boolean globalChatDefault,
        String timezone,
        int foliaHeldWorldsMax,
        boolean rewardboxEnabled,
        boolean scriptEnabled,
        long scriptTimeoutMs,
        boolean scriptFailOnError,
        int monitorMsptP95Ms,
        int monitorMsptP95EnterMs,
        int monitorMemorySlopeMbPerMin,
        int monitorQueueBacklogSeconds,
        Map<String, List<String>> actionPipelines,
        boolean matchmakingEnabled,
        int matchmakingTargetSize,
        int matchmakingRecruitTtlSeconds,
        int reconnectGraceSeconds,
        String storageBackend,
        int buildBlocksPerTick,
        int buildComputeBudgetMs,
        long buildMaxTemplateBlocks,
        int buildConcurrentInstances,
        int buildPreviewMaxCopies,
        int editorBackupKeep,
        List<String> queuePriorityPermissions
) {

    public RandomConfig.Limits generationLimits() {
        return RandomConfig.Limits.of(buildBlocksPerTick, buildComputeBudgetMs, buildMaxTemplateBlocks,
                buildConcurrentInstances);
    }
    static final String CURRENT_VERSION = "1.0.0";

    public static AppConfig defaults() {
        return new AppConfig(
                "zh_CN",
                CURRENT_VERSION,
                false,
                30,
                20,
                "blacklist",
                List.of(),
                List.of(),
                4,
                "public",
                "Default",
                "Default",
                "",
                true,
                false,
                "",
                10,
                true,
                true,
                5000L,
                false,
                55,
                200,
                64,
                5,
                Map.of(),
                true,
                0,
                300,
                0,
                "file",
                8192,
                500,
                2_000_000L,
                4,
                9,
                5,
                List.of("emakidungeon.queue.priority")
        );
    }

    public static AppConfig parse(YamlSection section) {
        AppConfig defaults = defaults();
        Map<String, List<String>> actionPipelines = new LinkedHashMap<>();
        YamlSection action = section.getSection("action");
        if (action != null) {
            for (String segment : action.getKeys(false)) {
                List<String> lines = new ArrayList<>();
                for (Object raw : action.getList(segment)) {
                    lines.add(String.valueOf(raw));
                }
                if (!lines.isEmpty()) {
                    actionPipelines.put(segment, List.copyOf(lines));
                }
            }
        }
        return new AppConfig(
                section.getString("language", defaults.language()),
                section.getString("version", defaults.version()),
                section.getBoolean("debug.enabled", defaults.debugEnabled()),
                section.getInt("debug.retention-days", defaults.debugRetentionDays()),
                section.getInt("limit.max-instances", defaults.maxInstances()),
                section.getString("commands.mode", defaults.commandsMode()),
                section.getStringList("commands.rules"),
                section.getStringList("escape.blacklist"),
                section.getInt("party.max-size", defaults.partyMaxSize()),
                section.getString("party.invite-mode", defaults.partyInviteMode()),
                section.getString("TeamPlugin", defaults.teamPlugin()),
                section.getString("ChatPlugin", defaults.chatPlugin()),
                section.getString("chat-adapters.session-id", defaults.chatAdapterSessionId()),
                section.getBoolean("team-adapters.listen-lifecycle", defaults.teamAdapterListenLifecycle()),
                section.getBoolean("isolation.global-chat-default", defaults.globalChatDefault()),
                section.getString("general.timezone", defaults.timezone()),
                section.getInt("folia.held-worlds-max", defaults.foliaHeldWorldsMax()),
                section.getBoolean("rewardbox.enabled", defaults.rewardboxEnabled()),
                section.getBoolean("script.enabled", defaults.scriptEnabled()),
                section.getInt("script.timeout-ms", (int) defaults.scriptTimeoutMs()),
                section.getBoolean("script.fail-on-error", defaults.scriptFailOnError()),
                section.getInt("monitor.mspt-p95-ms", defaults.monitorMsptP95Ms()),
                section.getInt("monitor.mspt-p95-enter-ms", defaults.monitorMsptP95EnterMs()),
                section.getInt("monitor.memory-slope-mb-per-min", defaults.monitorMemorySlopeMbPerMin()),
                section.getInt("monitor.queue-backlog-seconds", defaults.monitorQueueBacklogSeconds()),
                Map.copyOf(actionPipelines),
                section.getBoolean("matchmaking.enabled", defaults.matchmakingEnabled()),
                section.getInt("matchmaking.target-size", defaults.matchmakingTargetSize()),
                section.getInt("matchmaking.recruit-ttl-seconds", defaults.matchmakingRecruitTtlSeconds()),
                section.getInt("recovery.reconnect-grace-seconds", defaults.reconnectGraceSeconds()),
                section.getString("storage.backend", defaults.storageBackend()),
                section.getInt("limits.blocks-per-tick", defaults.buildBlocksPerTick()),
                section.getInt("limits.compute-budget-ms", defaults.buildComputeBudgetMs()),
                section.getDouble("limits.max-template-blocks", (double) defaults.buildMaxTemplateBlocks()).longValue(),
                section.getInt("limits.concurrent-instances", defaults.buildConcurrentInstances()),
                section.getInt("limits.preview-max-copies", defaults.buildPreviewMaxCopies()),
                section.getInt("limits.editor-backup-keep", defaults.editorBackupKeep()),
                queuePriorityPermissions(section, defaults)
        );
    }

    private static List<String> queuePriorityPermissions(YamlSection section, AppConfig defaults) {
        if (!section.contains("queue.priority-permissions")) {
            return defaults.queuePriorityPermissions();
        }
        List<String> configured = new ArrayList<>();
        for (String node : section.getStringList("queue.priority-permissions")) {
            if (node != null && !node.isBlank()) {
                configured.add(node.trim());
            }
        }
        return List.copyOf(configured);
    }

    public boolean databaseBackend() {
        return "database".equalsIgnoreCase(storageBackend);
    }
}
