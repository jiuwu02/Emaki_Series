package emaki.jiuwu.craft.corelib.script;

import java.util.concurrent.atomic.AtomicReference;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Engine;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.corelib.api.script.ScriptEngine;
import emaki.jiuwu.craft.corelib.api.script.ScriptResult;
import emaki.jiuwu.craft.corelib.api.debug.FailureRecorder;

public final class GraalJsEngine implements ScriptEngine {

    private static final String LANGUAGE_ID = "js";
    private static final AtomicReference<GraalJsEngine> instance = new AtomicReference<>();

    private final Engine sharedEngine;
    private final WatchdogExecutor watchdog;
    private final CompiledScriptCache cache;
    private volatile boolean closed;

    private GraalJsEngine() {
        this.sharedEngine = Engine.newBuilder(LANGUAGE_ID)
                .option("engine.WarnInterpreterOnly", "false")
                .build();
        this.watchdog = new WatchdogExecutor();
        this.cache = new CompiledScriptCache();
    }

    public static @NotNull GraalJsEngine getInstance() {
        if (instance.get() == null) {
            synchronized (GraalJsEngine.class) {
                if (instance.get() == null) {
                    instance.set(new GraalJsEngine());
                }
            }
        }
        return instance.get();
    }

    public static void shutdownInstance() {
        GraalJsEngine current;
        synchronized (GraalJsEngine.class) {
            current = instance.getAndSet(null);
        }
        if (current != null) {
            current.shutdown();
        }
    }

    @Override
    public @NotNull ScriptResult eval(@NotNull String code,
                                       @NotNull Map<String, Object> bindings,
                                       long timeoutMs) {
        if (code == null) {
            throw new IllegalArgumentException("code 不能为 null");
        }
        if (bindings == null) {
            throw new IllegalArgumentException("bindings 不能为 null");
        }
        if (timeoutMs <= 0) {
            throw new IllegalArgumentException("timeoutMs 必须为正数, 实际: " + timeoutMs);
        }

        if (closed) {
            return ScriptResult.error(new IllegalStateException("脚本引擎已关停, 评估请求被拒绝"));
        }

        Source source = cache.getOrCompile(code, "eval-" + System.currentTimeMillis());
        Context context = createContext();
        try {
            injectBindings(context, bindings);
            return watchdog.evalWithTimeout(context, source, timeoutMs);
        } finally {
            closeQuietly(context);
        }
    }

    public void shutdown() {
        closed = true;
        cache.clear();
        watchdog.shutdown();
        sharedEngine.close(true);
    }

    private Context createContext() {
        return Context.newBuilder(LANGUAGE_ID)
                .engine(sharedEngine)
                .allowHostAccess(HostAccess.EXPLICIT)
                .allowHostClassLookup(className -> false)
                .build();
    }

    private void injectBindings(Context context, Map<String, Object> bindings) {
        Value jsBindings = context.getBindings(LANGUAGE_ID);
        for (Map.Entry<String, Object> entry : bindings.entrySet()) {
            jsBindings.putMember(entry.getKey(), entry.getValue());
        }
    }

    private void closeQuietly(Context context) {
        try {
            context.close();
        } catch (Exception ignored) {
            FailureRecorder.recordIgnoredFailure("EmakiCoreLib", "GraalJsEngine.java#1", ignored);
        }
    }

    private static final class WatchdogExecutor {

        private static final long SHUTDOWN_GRACE_MILLIS = 500L;

        private final ScheduledExecutorService scheduler;
        private final ExecutorService evaluationExecutor;

        WatchdogExecutor() {
            this.scheduler = Executors.newScheduledThreadPool(1, runnable -> {
                Thread thread = new Thread(runnable, "GraalJS-Watchdog");
                thread.setDaemon(true);
                return thread;
            });
            this.evaluationExecutor = Executors.newFixedThreadPool(
                    Math.max(1, Runtime.getRuntime().availableProcessors() - 1),
                    runnable -> {
                        Thread thread = new Thread(runnable, "GraalJS-Eval");
                        thread.setDaemon(true);
                        return thread;
                    });
        }

        ScriptResult evalWithTimeout(Context context, Source source, long timeoutMs) {
            CompletableFuture<Value> future;
            ScheduledFuture<?> killer;
            try {
                future = CompletableFuture.supplyAsync(
                        () -> context.eval(source), evaluationExecutor
                );
                killer = scheduler.schedule(
                        () -> {
                            try {
                                context.interrupt(Duration.ofMillis(100));
                            } catch (TimeoutException e) {
                                FailureRecorder.recordIgnoredFailure("EmakiCoreLib", "GraalJsEngine.java#2", e);
                            }
                            context.close(true);
                        },
                        timeoutMs,
                        TimeUnit.MILLISECONDS
                );
            } catch (RejectedExecutionException exception) {
                return ScriptResult.error(exception);
            }

            try {
                Value result = future.get(timeoutMs + 200, TimeUnit.MILLISECONDS);
                killer.cancel(false);
                Object javaValue = result.isHostObject() ? result.asHostObject()
                        : result.isNull() ? null
                        : convertToJava(result);
                return ScriptResult.success(javaValue);
            } catch (TimeoutException exception) {
                killer.cancel(false);
                return ScriptResult.timeout();
            } catch (ExecutionException exception) {
                killer.cancel(false);
                Throwable cause = exception.getCause();
                if (cause instanceof PolyglotException polyglotException) {
                    if (polyglotException.isCancelled()) {
                        return ScriptResult.interrupted();
                    }
                }
                return ScriptResult.error(cause != null ? cause : exception);
            } catch (InterruptedException exception) {
                killer.cancel(false);
                Thread.currentThread().interrupt();
                return ScriptResult.interrupted();
            } catch (CancellationException exception) {
                killer.cancel(false);
                return ScriptResult.interrupted();
            }
        }

        void shutdown() {
            evaluationExecutor.shutdown();
            scheduler.shutdown();
            try {
                if (!evaluationExecutor.awaitTermination(SHUTDOWN_GRACE_MILLIS, TimeUnit.MILLISECONDS)) {
                    evaluationExecutor.shutdownNow();
                }
                if (!scheduler.awaitTermination(SHUTDOWN_GRACE_MILLIS, TimeUnit.MILLISECONDS)) {
                    scheduler.shutdownNow();
                }
            } catch (InterruptedException exception) {
                evaluationExecutor.shutdownNow();
                scheduler.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }

        private Object convertToJava(Value value) {
            if (value.isBoolean()) {
                return value.asBoolean();
            }
            if (value.isNumber()) {
                if (value.fitsInInt()) {
                    return value.asInt();
                }
                if (value.fitsInLong()) {
                    return value.asLong();
                }
                return value.asDouble();
            }
            if (value.isString()) {
                return value.asString();
            }
            return value.toString();
        }
    }
}
