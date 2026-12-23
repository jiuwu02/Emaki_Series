package emaki.jiuwu.craft.corelib.api.runtime;

import emaki.jiuwu.craft.corelib.api.runtime.RuntimeComponents;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.corelib.api.async.AsyncTaskScheduler;
import emaki.jiuwu.craft.corelib.api.bootstrap.BootstrapAssemblies;
import emaki.jiuwu.craft.corelib.api.bootstrap.BootstrapHooks;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.log.EmakiLog;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import java.util.Map;

public abstract class AbstractLifecycleCoordinator<P, C extends RuntimeComponents> {

    public abstract C initialize(P plugin);

    protected final BootstrapHooks bootstrapHooks(BooleanSupplier installDefaultData,
            BootstrapAssemblies.VersionedMergeHook afterVersionedMerge,
            Runnable afterBootstrap) {
        return BootstrapAssemblies.hooks(installDefaultData, afterVersionedMerge, afterBootstrap);
    }

    protected final <T> BooleanSupplier releaseDefaultData(YamlConfigLoader<T> loader,
            Predicate<T> enabled) {
        return BootstrapAssemblies.releaseDefaultData(loader, enabled);
    }

    protected final LanguageAccess moduleLanguageLoader(JavaPlugin plugin) {
        return BootstrapAssemblies.moduleLanguageLoader(plugin);
    }

    protected final void notifyProgress(Consumer<String> progressListener, String message) {
        if (progressListener == null || message == null || message.isBlank()) {
            return;
        }
        progressListener.accept(message);
    }

    protected final void runReloadStage(String stageName,
            Runnable stage,
            BiConsumer<String, Exception> failureHandler) {
        try {
            stage.run();
        } catch (RuntimeException exception) {
            if (failureHandler != null) {
                try {
                    failureHandler.accept(stageName, exception);
                } catch (RuntimeException handlerFailure) {
                    exception.addSuppressed(handlerFailure);
                }
            }
            throw exception;
        }
    }

    protected final <T> CompletableFuture<T> runReloadStageAsync(AsyncTaskScheduler scheduler, ReloadStageConfig<T> config) {
        if (config == null) {
            return CompletableFuture.completedFuture(null);
        }
        notifyProgress(config.progressListener(), config.progressMessage());
        if (scheduler == null) {
            try {
                runReloadStage(config.stageName(), config.stage(), config.failureHandler());
                return CompletableFuture.completedFuture(config.passthrough());
            } catch (RuntimeException exception) {
                return failedFuture(exception);
            }
        }
        String taskPrefix = config.taskPrefix();
        String taskName = (taskPrefix == null || taskPrefix.isBlank() ? "reload" : taskPrefix) + "-" + config.stageName();
        return scheduler.supplyAsync(taskName, () -> {
            runReloadStage(config.stageName(), config.stage(), config.failureHandler());
            return config.passthrough();
        });
    }

    protected final <L, R> CompletableFuture<R> runReloadPipelineAsync(AsyncTaskScheduler scheduler,
            EmakiScheduling scheduling,
            Plugin executionOwner,
            ReloadPipelineConfig<L, R> config) {
        if (config == null) {
            return CompletableFuture.completedFuture(null);
        }
        if (scheduler == null) {
            try {
                notifyProgress(config.progressListener(), config.loadProgressMessage());
                L loaded = config.asyncLoad() == null ? null : config.asyncLoad().get();
                notifyProgress(config.progressListener(), config.applyProgressMessage());
                R result = config.syncApply() == null ? null : config.syncApply().apply(loaded);
                if (config.postRefresh() != null) {
                    notifyProgress(config.progressListener(), config.postRefreshProgressMessage());
                    config.postRefresh().accept(result);
                }
                return CompletableFuture.completedFuture(result);
            } catch (Exception exception) {
                handleReloadPipelineFailure(config, config.applyStageName(), exception, executionOwner);
                return failedFuture(exception);
            }
        }
        if (scheduling == null || executionOwner == null) {
            IllegalStateException exception = new IllegalStateException(
                    "重载管道需要为全局应用阶段提供 EmakiScheduling 与所属插件");
            handleReloadPipelineFailure(config, config.applyStageName(), exception, executionOwner);
            return failedFuture(exception);
        }
        String prefix = config.taskPrefix() == null || config.taskPrefix().isBlank() ? "reload" : config.taskPrefix();
        notifyProgress(config.progressListener(), config.loadProgressMessage());
        return scheduler.supplyAsync(prefix + "-" + config.loadStageName(), () -> {
            try {
                return config.asyncLoad() == null ? null : config.asyncLoad().get();
            } catch (Exception exception) {
                handleReloadPipelineFailure(config, config.loadStageName(), exception, executionOwner);
                throw new CompletionException(exception);
            }
        }).thenCompose(loaded -> runReloadApplyOnGlobal(scheduling, executionOwner, loaded, config));
    }

    private <L, R> CompletableFuture<R> runReloadApplyOnGlobal(EmakiScheduling scheduling,
            Plugin executionOwner,
            L loaded,
            ReloadPipelineConfig<L, R> config) {
        CompletableFuture<R> future = new CompletableFuture<>();
        notifyProgress(config.progressListener(), config.applyProgressMessage());
        Runnable task = () -> {
            try {
                R result = config.syncApply() == null ? null : config.syncApply().apply(loaded);
                if (config.postRefresh() != null) {
                    notifyProgress(config.progressListener(), config.postRefreshProgressMessage());
                    config.postRefresh().accept(result);
                }
                future.complete(result);
            } catch (Exception exception) {
                handleReloadPipelineFailure(config, config.applyStageName(), exception, executionOwner);
                future.completeExceptionally(exception);
            }
        };
        try {
            var scheduled = scheduling.runGlobal(executionOwner, task);
            if (scheduled == null || scheduled.cancelled()) {
                RejectedExecutionException exception = new RejectedExecutionException(
                        "重载管道的全局应用阶段被拒绝");
                handleReloadPipelineFailure(config, config.applyStageName(), exception, executionOwner);
                future.completeExceptionally(exception);
            }
        } catch (RuntimeException exception) {
            handleReloadPipelineFailure(config, config.applyStageName(), exception, executionOwner);
            future.completeExceptionally(exception);
        }
        return future;
    }

    private <L, R> void handleReloadPipelineFailure(ReloadPipelineConfig<L, R> config,
            String stageName,
            Exception exception,
            Plugin rollbackLogOwner) {
        if (config.rollback() != null) {
            try {
                config.rollback().accept(exception);
            } catch (Exception rollbackFailure) {
                logRollbackFailure(rollbackLogOwner, stageName, exception, rollbackFailure);
            }
        }
        if (config.failureHandler() != null) {
            config.failureHandler().accept(stageName, exception);
        }
    }

    private void logRollbackFailure(Plugin rollbackLogOwner,
            String stageName,
            Exception stageFailure,
            Exception rollbackFailure) {
        Logger logger = rollbackLogOwner == null ? EmakiLog.of("EmakiCoreLib") : rollbackLogOwner.getLogger();
        LogTags.send(logger, LogTag.RELOAD, Level.SEVERE, "reload.rollback_failed", Map.of("stage", stageName, "stage_failure", stageFailure, "rollback_failure", rollbackFailure), rollbackFailure);
    }

    private static <T> CompletableFuture<T> failedFuture(Throwable throwable) {
        CompletableFuture<T> future = new CompletableFuture<>();
        future.completeExceptionally(throwable);
        return future;
    }

    public record ReloadStageConfig<T>(String taskPrefix,
            String stageName,
            String progressMessage,
            Consumer<String> progressListener,
            Runnable stage,
            T passthrough,
            BiConsumer<String, Exception> failureHandler) {

    }

    public record ReloadPipelineConfig<L, R>(String taskPrefix,
            String loadStageName,
            String loadProgressMessage,
            Supplier<L> asyncLoad,
            String applyStageName,
            String applyProgressMessage,
            Function<L, R> syncApply,
            String postRefreshProgressMessage,
            Consumer<R> postRefresh,
            Consumer<Throwable> rollback,
            BiConsumer<String, Exception> failureHandler,
            Consumer<String> progressListener) {

    }
}
