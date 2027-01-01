package emaki.jiuwu.craft.dungeon.random;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import emaki.jiuwu.craft.corelib.api.debug.FailureRecorder;
import emaki.jiuwu.craft.dungeon.random.RandomDungeonService.Result;

final class LayoutJobs {

    private static final int WORKERS = Math.clamp(Runtime.getRuntime().availableProcessors() / 2, 1, 2);
    private static final int QUEUE_LIMIT = 4;
    private static final long REQUEST_LIMIT_NANOS = TimeUnit.SECONDS.toNanos(10);
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(WORKERS, WORKERS,
            30L, TimeUnit.SECONDS, new ArrayBlockingQueue<>(QUEUE_LIMIT),
            Thread.ofPlatform().daemon().name("emaki-dungeon-layout-", 1L).factory());
    private final Map<UUID, Job> pending = new LinkedHashMap<>();
    private volatile boolean closed;

    private static final class Job implements BooleanSupplier {
        private final UUID owner;
        private final boolean createsInstance;
        private final long deadline = System.nanoTime() + REQUEST_LIMIT_NANOS;
        private final FutureTask<Supplier<Result>> work;
        private final Consumer<Result> reply;
        private volatile boolean cancelled;

        private Job(UUID owner, boolean createsInstance, Function<BooleanSupplier, Supplier<Result>> search,
                Consumer<Result> reply) {
            this.owner = owner;
            this.createsInstance = createsInstance;
            this.reply = reply;
            this.work = new FutureTask<>(() -> {
                if (getAsBoolean()) {
                    return LayoutJobs::timeout;
                }
                Supplier<Result> finish = search.apply(this);
                return getAsBoolean() ? LayoutJobs::timeout : finish;
            });
        }

        @Override
        public boolean getAsBoolean() {
            return cancelled || Thread.currentThread().isInterrupted() || System.nanoTime() - deadline >= 0;
        }
    }

    synchronized Result submit(UUID owner, int instanceLimit, IntSupplier activeInstances,
            Function<BooleanSupplier, Supplier<Result>> search, Consumer<Result> reply) {
        if (closed || pending.containsKey(owner) || pending.size() >= WORKERS + QUEUE_LIMIT) {
            return busy();
        }
        if (activeInstances != null) {
            int active = activeInstances.getAsInt();
            for (Job job : pending.values()) {
                if (job.createsInstance) {
                    active++;
                }
            }
            if (active >= instanceLimit) {
                return Result.fail("random.create_busy", Map.of("active", String.valueOf(active)));
            }
        }
        Job job = new Job(owner, activeInstances != null, search, reply);
        try {
            workers.execute(job.work);
        } catch (RejectedExecutionException exception) {
            return busy();
        }
        pending.put(owner, job);
        return Result.ok("random.search_queued", Map.of());
    }

    void drain() {
        Job job = nextReady();
        if (job == null) {
            return;
        }
        Result result;
        try {
            if (closed || job.cancelled) {
                return;
            }
            if (System.nanoTime() - job.deadline >= 0) {
                if (!job.work.isDone()) {
                    job.work.cancel(true);
                    workers.remove(job.work);
                }
                result = timeout();
            } else if (job.work.state() == Future.State.FAILED) {
                result = failed(job.work.exceptionNow());
            } else {
                result = job.work.resultNow().get();
            }
        } catch (RuntimeException exception) {
            result = failed(exception);
        } finally {
            synchronized (this) {
                pending.remove(job.owner, job);
            }
        }
        if (!closed && !job.cancelled) {
            try {
                job.reply.accept(result);
            } catch (RuntimeException exception) {
                FailureRecorder.recordIgnoredFailure("EmakiDungeon", "random.layout.reply", exception);
            }
        }
    }

    private synchronized Job nextReady() {
        for (Job job : pending.values()) {
            if (job.work.isDone() || System.nanoTime() - job.deadline >= 0) {
                return job;
            }
        }
        return null;
    }

    synchronized void cancel(UUID owner) {
        Job job = pending.remove(owner);
        if (job != null) {
            job.cancelled = true;
            job.work.cancel(true);
            workers.remove(job.work);
        }
    }

    synchronized void close() {
        closed = true;
        for (Job job : pending.values()) {
            job.cancelled = true;
            job.work.cancel(true);
        }
        pending.clear();
        workers.shutdownNow();
    }

    boolean closed() {
        return closed;
    }

    static Result busy() {
        return Result.fail("random.search_busy", Map.of());
    }

    static Result timeout() {
        return Result.fail("random.search_timeout", Map.of());
    }

    static Result failed(Throwable cause) {
        FailureRecorder.recordIgnoredFailure("EmakiDungeon", "random.layout", cause);
        return Result.fail("random.search_failed", Map.of());
    }
}
