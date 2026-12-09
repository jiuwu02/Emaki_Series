package emaki.jiuwu.craft.corelib.config.precheck;

import java.util.List;

public record ConfigPrecheckFixResult(int fixed, int failed, ConfigPrecheckReport report, List<ConfigPrecheckFixOutcome> outcomes) {

    public ConfigPrecheckFixResult {
        fixed = Math.max(0, fixed);
        failed = Math.max(0, failed);
        report = report == null ? ConfigPrecheckReport.empty() : report;
        outcomes = outcomes == null ? List.of() : List.copyOf(outcomes);
    }

    public ConfigPrecheckFixResult(int fixed, int failed, ConfigPrecheckReport report) {
        this(fixed, failed, report, List.of());
    }
}
