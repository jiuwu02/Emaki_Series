package emaki.jiuwu.craft.corelib.api.config.precheck;

import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckReport;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckService;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckMessages;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;

public final class ConfigCommitGate {

    private ConfigCommitGate() {
    }

    public record Result(boolean committed, String moduleId, List<String> failures) {

        public Result {
            moduleId = Texts.isBlank(moduleId) ? "" : moduleId;
            failures = failures == null ? List.of() : List.copyOf(failures);
        }

        public boolean rejected() {
            return !committed;
        }
    }

    public static <T> Result commit(MessageAccess messages,
            String moduleId,
            Supplier<T> currentReader,
            Supplier<T> candidateLoader,
            Consumer<T> restorer) {
        if (candidateLoader == null) {
            return new Result(false, moduleId, List.of("配置提交关卡未收到候选加载器"));
        }
        T previous = currentReader == null ? null : currentReader.get();
        candidateLoader.get();
        Result result = evaluate(messages, moduleId);
        if (result.rejected() && restorer != null) {

            restorer.accept(previous);
        }
        return result;
    }

    public static Result evaluate(MessageAccess messages, String moduleId) {
        if (Texts.isBlank(moduleId)) {
            return new Result(false, moduleId, List.of("配置提交关卡收到空的模块 id"));
        }
        ConfigPrecheckService precheckService = EmakiCoreLibApi.requireService(ConfigPrecheckService.class);
        if (precheckService == null) {

            return new Result(false, moduleId, List.of("配置预检服务不可用"));
        }
        ConfigPrecheckReport report = precheckService
                .checkModule(EmakiCoreLibApi.configModel(), moduleId);
        if (messages != null) {
            ConfigPrecheckMessages.logReport(messages, moduleId, report);
        }
        if (report == null) {
            return new Result(false, moduleId, List.of("配置预检未产生报告"));
        }
        if (report.success()) {
            return new Result(true, moduleId, List.of());
        }
        return new Result(false, moduleId,
                messages == null ? List.of() : report.formatLines(messages, moduleId));
    }
}
