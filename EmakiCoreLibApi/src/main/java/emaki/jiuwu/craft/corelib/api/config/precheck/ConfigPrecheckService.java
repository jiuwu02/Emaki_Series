package emaki.jiuwu.craft.corelib.api.config.precheck;
import emaki.jiuwu.craft.corelib.api.config.precheck.CoreLibConfigPrecheckContributor;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckRegistry;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckContributor;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckContext;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckFixResult;

import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckFixOutcome;

import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckResult;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckReport;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckIssue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import emaki.jiuwu.craft.corelib.api.CoreLibConfig;
import emaki.jiuwu.craft.corelib.api.action.pipeline.registry.StageRegistry;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckSeverity;

public final class ConfigPrecheckService {

    private static final String MESSAGE_PREFIX = "console.config_precheck.messages.";

    private final ConfigPrecheckRegistry registry = new ConfigPrecheckRegistry();
    private final Supplier<? extends MessageAccess> messagesSupplier;
    private ConfigPrecheckReport lastReport = ConfigPrecheckReport.empty();
    private StageRegistry stageRegistry;

    public ConfigPrecheckService() {
        this(() -> null);
    }

    public ConfigPrecheckService(MessageAccess messages) {
        this(() -> messages);
    }

    private ConfigPrecheckService(Supplier<? extends MessageAccess> messagesSupplier) {
        this.messagesSupplier = messagesSupplier == null ? () -> null : messagesSupplier;
        registry.register(new CoreLibConfigPrecheckContributor(this.messagesSupplier));
    }

    public void configure(StageRegistry stageRegistry) {
        this.stageRegistry = stageRegistry;
    }

    public ConfigPrecheckRegistry registry() {
        return registry;
    }

    public ConfigPrecheckReport checkAll(CoreLibConfig config) {
        return run(config, registry.all());
    }

    public ConfigPrecheckReport checkModule(CoreLibConfig config, String module) {
        ConfigPrecheckContributor contributor = registry.get(module);
        if (contributor == null) {
            String moduleId = Texts.isBlank(module) ? "unknown" : Texts.lower(module);
            ConfigPrecheckIssue issue = ConfigPrecheckIssue.of(
                    moduleId,
                    "",
                    ConfigPrecheckSeverity.ERROR,
                    message("unknown_module", Map.of("modules", String.join(", ", registry.moduleIds())))
            );
            lastReport = new ConfigPrecheckReport(
                    Instant.now(),
                    List.of(new ConfigPrecheckResult(moduleId, List.of(issue)))
            );
            return lastReport;
        }
        return run(config, List.of(contributor));
    }

    public ConfigPrecheckReport lastReport() {
        return lastReport;
    }

    public ConfigPrecheckFixResult fix(CoreLibConfig config, @Nullable String module) {
        List<ConfigPrecheckContributor> contributors;
        if (Texts.isBlank(module)) {
            contributors = registry.all();
        } else {
            ConfigPrecheckContributor contributor = registry.get(module);
            if (contributor == null) {
                ConfigPrecheckReport unknown = checkModule(config, module);
                return new ConfigPrecheckFixResult(0, 0, unknown);
            }
            contributors = List.of(contributor);
        }
        ConfigPrecheckReport before = run(config, contributors);
        int fixed = 0;
        int failed = 0;
        List<ConfigPrecheckFixOutcome> outcomes = new ArrayList<>();
        for (ConfigPrecheckIssue issue : before.issues()) {
            if (issue.fix() == null) {
                continue;
            }
            ConfigPrecheckContributor contributor = registry.get(issue.module());
            boolean applied = contributor != null && contributor.supportsFix()
                    && contributor.applyFix(issue.fix());
            if (applied) {
                fixed++;
            } else {
                failed++;
            }
            outcomes.add(new ConfigPrecheckFixOutcome(issue.module(), issue.path(), issue.fix().kind(), applied));
        }
        ConfigPrecheckReport after = run(config, contributors);
        return new ConfigPrecheckFixResult(fixed, failed, after, outcomes);
    }

    private ConfigPrecheckReport run(CoreLibConfig config, List<ConfigPrecheckContributor> contributors) {
        CoreLibConfig safeConfig = config == null ? CoreLibConfig.defaults() : config;

        ConfigPrecheckContext context = ConfigPrecheckContext.of(stageRegistry,
                safeConfig.actionTemplates(),
                safeConfig.pipelineConfig() == null ? null : safeConfig.pipelineConfig().toLimits());
        List<ConfigPrecheckResult> results = new ArrayList<>();
        for (ConfigPrecheckContributor contributor : contributors) {
            try {
                results.add(contributor.check(safeConfig, context));
            } catch (RuntimeException exception) {
                String error = Texts.toStringSafe(exception.getMessage());
                if (Texts.isBlank(error)) {
                    error = exception.getClass().getSimpleName();
                }
                ConfigPrecheckIssue issue = ConfigPrecheckIssue.of(
                        contributor.module(),
                        "",
                        ConfigPrecheckSeverity.ERROR,
                        message("contributor_failed", Map.of("error", error))
                );
                results.add(new ConfigPrecheckResult(contributor.module(), List.of(issue)));
            }
        }
        lastReport = new ConfigPrecheckReport(Instant.now(), results);
        return lastReport;
    }

    private String message(String key, Map<String, ?> replacements) {
        String messageKey = MESSAGE_PREFIX + Texts.toStringSafe(key);
        MessageAccess messages = messagesSupplier.get();
        if (messages == null) {
            return messageKey;
        }
        return messages.message(messageKey, replacements == null ? Map.of() : replacements);
    }
}
