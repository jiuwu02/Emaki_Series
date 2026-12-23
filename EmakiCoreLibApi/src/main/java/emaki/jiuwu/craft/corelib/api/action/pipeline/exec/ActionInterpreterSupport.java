package emaki.jiuwu.craft.corelib.api.action.pipeline.exec;
import emaki.jiuwu.craft.corelib.api.action.pipeline.exec.StageGroup;

import emaki.jiuwu.craft.corelib.api.action.pipeline.exec.StageDispatcher;

import emaki.jiuwu.craft.corelib.api.action.pipeline.exec.StageInvoker;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import emaki.jiuwu.craft.corelib.api.action.pipeline.compile.ValueParsers;
import emaki.jiuwu.craft.corelib.api.action.pipeline.PipelineContext;
import emaki.jiuwu.craft.corelib.api.action.pipeline.ResolvedArguments;
import emaki.jiuwu.craft.corelib.api.action.pipeline.compile.ActionAst;
import emaki.jiuwu.craft.corelib.api.action.pipeline.compile.CompiledPipeline;
import emaki.jiuwu.craft.corelib.api.action.pipeline.compile.PipelineLimits;
import emaki.jiuwu.craft.corelib.api.action.pipeline.compile.PipelineParser;
import emaki.jiuwu.craft.corelib.api.action.pipeline.compile.StaticValidator;
import emaki.jiuwu.craft.corelib.api.random.WeightedPool;
import emaki.jiuwu.craft.corelib.api.action.CoreActionFailureKind;
import emaki.jiuwu.craft.corelib.api.action.CoreActionKeys;
import emaki.jiuwu.craft.corelib.api.action.CoreActionOutcome;
import emaki.jiuwu.craft.corelib.api.action.CoreActionStage;
import emaki.jiuwu.craft.corelib.api.action.CoreActionSubject;
import emaki.jiuwu.craft.corelib.api.action.CoreGateResult;
import emaki.jiuwu.craft.corelib.api.action.CoreSourceResult;
import emaki.jiuwu.craft.corelib.api.action.CoreStageKind;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetRequirement;
import emaki.jiuwu.craft.corelib.api.expression.ExpressionEngine;
import emaki.jiuwu.craft.corelib.api.runtime.ExecutionDomain;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import java.util.LinkedHashSet;

public final class ActionInterpreterSupport {

    public static long groupTimeout(StageGroup group) {

        long timeout = 0L;
        for (StageGroup.Member member : group.members()) {
            timeout = Math.max(timeout, member.handle().timeoutMillis());
        }
        return timeout <= 0L ? 30_000L : timeout;
}

    public static String groupName(StageGroup group) {
        StringBuilder builder = new StringBuilder();
        for (StageGroup.Member member : group.members()) {
            if (!builder.isEmpty()) {
                builder.append('+');
            }
            builder.append(member.handle().id());
        }
        return builder.toString();
}

    public static CoreActionOutcome throwableOutcome(Throwable throwable) {
        Throwable cause = throwable;
        while (cause instanceof CompletionException
                || cause instanceof ExecutionException) {
            cause = cause.getCause();
        }
        if (cause instanceof TimeoutException) {
            return CoreActionOutcome.failure(CoreActionFailureKind.TIMEOUT, "action.run.timeout");
        }
        if (cause instanceof CancellationException) {
            return CoreActionOutcome.failure(CoreActionFailureKind.OWNER_DISABLED, "action.run.cancelled");
        }
        if (cause instanceof StageDispatcher.OwnerDisabledException) {
            return CoreActionOutcome.failure(CoreActionFailureKind.OWNER_DISABLED,
                    "action.run.owner_disabled", Map.of("error", Texts.toStringSafe(cause.getMessage())));
        }
        if (cause instanceof StageDispatcher.StageRetiredException) {
            return CoreActionOutcome.failure(CoreActionFailureKind.MISSING_CONTEXT,
                    "action.run.target_retired", Map.of("error", Texts.toStringSafe(cause.getMessage())));
        }
        return CoreActionOutcome.failure(CoreActionFailureKind.INTERNAL_ERROR, "action.run.exception",
                Map.of("error", cause == null ? "" : Texts.toStringSafe(cause.getMessage())));
}

    public static CoreActionOutcome.Failure firstFailure(List<CoreActionOutcome> outcomes) {
        for (CoreActionOutcome outcome : outcomes) {
            if (outcome instanceof CoreActionOutcome.Failure failure) {
                return failure;
            }
        }
        return new CoreActionOutcome.Failure(CoreActionFailureKind.INTERNAL_ERROR,
                "action.run.exception", Map.of());
}

    public static ResolvedArguments arguments(StageInvoker.Handle handle, Map<String, String> rendered) {
        return ResolvedArguments.of(rendered, handle.parameters());
}

    static Map<String, String> render(PipelineContext context, Map<String, String> raw) {
        if (raw.isEmpty()) {
            return Map.of();
        }
        Map<String, String> rendered = new LinkedHashMap<>();
        raw.forEach((key, value) -> rendered.put(key, context.render(value)));
        return Map.copyOf(rendered);
}

    public static Entity entityTarget(PipelineContext context, CoreActionSubject subject) {
        Entity entity = subject.entityOrNull();
        return entity == null ? context.caster().entityOrNull() : entity;
}
}
