package emaki.jiuwu.craft.corelib.api.config.precheck;

import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckFixOutcome;

import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckReport;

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