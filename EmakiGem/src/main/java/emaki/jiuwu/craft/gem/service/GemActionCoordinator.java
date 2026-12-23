package emaki.jiuwu.craft.gem.service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.action.pipeline.ActionLineRunner;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.gem.EmakiGemPlugin;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import java.util.logging.Level;

public final class GemActionCoordinator {

    public record ExecutionResult(boolean success, String message) {

        public static ExecutionResult ok() {
            return new ExecutionResult(true, "");
        }

        public static ExecutionResult failure(String message) {
            return new ExecutionResult(false, Texts.toStringSafe(message));
        }
    }

    private static final String RUNNER_UNAVAILABLE = "动作执行器不可用";

    private static final String UNKNOWN_FAILURE = "未知动作失败";

    private final EmakiGemPlugin plugin;
    private final ActionLineRunner actionLines;

    public GemActionCoordinator(EmakiGemPlugin plugin, ActionLineRunner actionLines) {
        this.plugin = plugin;
        this.actionLines = actionLines;
    }

    public ExecutionResult execute(Player player, String phase, List<String> actions, Map<String, ?> placeholders) {
        if (actions == null || actions.isEmpty()) {
            return ExecutionResult.ok();
        }
        if (!available()) {
            return ExecutionResult.failure(RUNNER_UNAVAILABLE);
        }
        executeAsync(actionLines, player, phase, actions, placeholders);
        return ExecutionResult.ok();
    }

    public CompletionStage<ExecutionResult> executeAsync(Player player,
            String phase,
            List<String> actions,
            Map<String, ?> placeholders) {
        if (actions == null || actions.isEmpty()) {
            return CompletableFuture.completedFuture(ExecutionResult.ok());
        }
        if (!available()) {
            return CompletableFuture.completedFuture(ExecutionResult.failure(RUNNER_UNAVAILABLE));
        }
        return executeAsync(actionLines, player, phase, actions, placeholders);
    }

    private boolean available() {
        return actionLines != null && actionLines.available();
    }

    private CompletionStage<ExecutionResult> executeAsync(ActionLineRunner runner,
            Player player,
            String phase,
            List<String> actions,
            Map<String, ?> placeholders) {
        return runner.run(actions, player, phase, false, placeholders, true).handle((success, throwable) -> {
            if (throwable != null) {
                String message = Texts.toStringSafe(throwable.getMessage());
                warnActionFailure(phase, message);
                return ExecutionResult.failure(message);
            }
            if (!Boolean.TRUE.equals(success)) {
                warnActionFailure(phase, UNKNOWN_FAILURE);
                return ExecutionResult.failure(UNKNOWN_FAILURE);
            }
            return ExecutionResult.ok();
        });
    }

    private void warnActionFailure(String phase, String message) {
        if (plugin != null) {
            LogTags.send(plugin, LogTag.ACTION, Level.WARNING, "action.gem_action_stage_failed", Map.of("phase", Texts.toStringSafe(phase), "message", Texts.toStringSafe(message)));
        }
    }
}
