package emaki.jiuwu.craft.corelib.api.async;

import emaki.jiuwu.craft.corelib.api.async.AsyncTaskSnapshot;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import emaki.jiuwu.craft.corelib.api.monitor.PerformanceMonitor;

public final class AsyncTaskScheduler implements AutoCloseable {

    public enum TaskPriority {
        HIGH(0),
        NORMAL(1),
        LOW(2);

        private final int sortOrder;

        TaskPriority(int sortOrder) {
            this.sortOrder = sortOrder;
        }

        int sortOrder() {
            return sortOrder;
        }
    }

    private static final long DEFAULT_TIMEOUT_MILLIS = 30_000L;
    private static final int DEFAULT_MAX_QUEUED_TASKS = Integer.getInteger(
            "emaki.async.maxQueuedTasks", 10_000);

    private final ThreadPoolExecutor executor;
    private final ScheduledExecutorService timeoutExecutor;
    private final long defaultTimeoutMillis;
    private final int maxQueuedTasks;
    private final PerformanceMonitor performanceMonitor;
    private final Object admissionLock = new Object();
    private final Set<PrioritizedTask<?>> tasks = new HashSet<>();
    private final Set<PrioritizedTask<?>> delayedTasks = new HashSet<>();
    private boolean acceptingTasks = true;
    private volatile boolean forcedShutdown;
    private long sequence;
    private final AtomicLong submitted = new AtomicLong();
    private final AtomicLong completed = new AtomicLong();
    private final AtomicLong failed = new AtomicLong();
    private final AtomicLong timedOut = new AtomicLong();
    private final AtomicInteger activeTasks = new AtomicInteger();

    public AsyncTaskScheduler(int threadCount,
            long defaultTimeoutMillis,
            String threadPrefix) {
        this(threadCount, defaultTimeoutMillis, threadPrefix, null);
    }

    public AsyncTaskScheduler(int threadCount,
            long defaultTimeoutMillis,
            String threadPrefix,
            PerformanceMonitor performanceMonitor) {
        this(threadCount, defaultTimeoutMillis, threadPrefix, performanceMonitor, false);
    }

    public AsyncTaskScheduler(int threadCount,
            long defaultTimeoutMillis,
            String threadPrefix,
            PerformanceMonitor performanceMonitor,
            boolean useVirtualThreads) {
        this(
                new ThreadPoolExecutor(
                        Math.max(1, threadCount),
                        Math.max(1, threadCount),
                        30L,
                        TimeUnit.SECONDS,
                        new PriorityBlockingQueue<>(),
                        new NamedThreadFactory(threadPrefix, useVirtualThreads)
                ),
                new ScheduledThreadPoolExecutor(1, new NamedThreadFactory(threadPrefix + "-timeout")),
                defaultTimeoutMillis,
                performanceMonitor
        );
    }

    public AsyncTaskScheduler(ThreadPoolExecutor executor,
            ScheduledExecutorService timeoutExecutor,
            long defaultTimeoutMillis,
            PerformanceMonitor performanceMonitor) {
        this(executor, timeoutExecutor, defaultTimeoutMillis,
                performanceMonitor, DEFAULT_MAX_QUEUED_TASKS);
    }

    public AsyncTaskScheduler(ThreadPoolExecutor executor,
            ScheduledExecutorService timeoutExecutor,
            long defaultTimeoutMillis,
            PerformanceMonitor performanceMonitor,
            int maxQueuedTasks) {
        this.executor = Objects.requireNonNull(executor, "executor");
        this.timeoutExecutor = Objects.requireNonNull(timeoutExecutor, "timeoutExecutor");
        this.defaultTimeoutMillis = defaultTimeoutMillis <= 0L ? DEFAULT_TIMEOUT_MILLIS : defaultTimeoutMillis;
        this.maxQueuedTasks = Math.max(0, maxQueuedTasks);
        this.performanceMonitor = performanceMonitor;
        this.executor.allowCoreThreadTimeOut(false);
    }

    public static AsyncTaskScheduler forPlugin(String threadPrefix,
            PerformanceMonitor performanceMonitor) {
        int threads = Math.max(2, Runtime.getRuntime().availableProcessors() / 2);
        return new AsyncTaskScheduler(threads, DEFAULT_TIMEOUT_MILLIS, threadPrefix, performanceMonitor);
    }

    public static AsyncTaskScheduler forPluginVirtual(String threadPrefix,
            PerformanceMonitor performanceMonitor) {
        int threads = Math.max(2, Runtime.getRuntime().availableProcessors() / 2);
        return new AsyncTaskScheduler(threads, DEFAULT_TIMEOUT_MILLIS, threadPrefix, performanceMonitor, true);
    }

    public <T> CompletableFuture<T> supplyAsync(String taskName, Supplier<T> supplier) {
        return supplyAsync(taskName, TaskPriority.NORMAL, defaultTimeoutMillis, supplier);
    }

    public <T> CompletableFuture<T> supplyAsync(String taskName, long timeoutMillis, Supplier<T> supplier) {
        return supplyAsync(taskName, TaskPriority.NORMAL, timeoutMillis, supplier);
    }

    public <T> CompletableFuture<T> supplyAsync(String taskName,
            TaskPriority priority,
            long timeoutMillis,
            Supplier<T> supplier) {
        Objects.requireNonNull(supplier, "supplier");
        PrioritizedTask<T> task = new PrioritizedTask<>(taskName, priority, supplier);
        submit(task, timeoutMillis);
        return task.future;
    }

    private void submit(PrioritizedTask<?> task, long timeoutMillis) {
        RejectedExecutionException rejection = null;
        synchronized (admissionLock) {
            if (task.future.isDone()) {
                return;
            }
            if (!acceptingTasks) {
                rejection = new RejectedExecutionException("异步调度器正在关闭");
            } else if (asyncQueueFull()) {
                failed.incrementAndGet();
                rejection = new RejectedExecutionException("异步任务队列已满, 任务: " + task.taskName);
            } else {
                delayedTasks.remove(task);
                task.sequence = ++sequence;
                tasks.add(task);
                submitted.incrementAndGet();
                activeTasks.incrementAndGet();
            }
        }
        if (rejection != null) {
            task.future.completeExceptionally(rejection);
            return;
        }
        try {
            if (task.future.isDone()) {
                return;
            }
            task.enqueue();
            if (task.future.isDone()) {
                if (!task.started) {
                    executor.remove(task);
                }
            } else if (timeoutMillis > 0L) {
                scheduleTimer(task, task::timeOut, timeoutMillis);
            }
        } catch (Throwable throwable) {
            task.fail(throwable);
        }
    }

    public CompletableFuture<Void> runAsync(String taskName, Runnable task) {
        return runAsync(taskName, TaskPriority.NORMAL, task);
    }

    public CompletableFuture<Void> runAsync(String taskName, TaskPriority priority, Runnable task) {
        Objects.requireNonNull(task, "task");
        return supplyAsync(taskName, priority, defaultTimeoutMillis, () -> {
            task.run();
            return null;
        });
    }

    public <T> CompletableFuture<T> schedule(String taskName,
            long delayMillis,
            long timeoutMillis,
            TaskPriority priority,
            Supplier<T> supplier) {
        Objects.requireNonNull(supplier, "supplier");
        PrioritizedTask<T> task = new PrioritizedTask<>(taskName, priority, supplier);
        synchronized (admissionLock) {
            if (!acceptingTasks) {
                return CompletableFuture.failedFuture(new RejectedExecutionException("异步调度器正在关闭"));
            }
            if (delayedTasks.size() >= maxQueuedTasks) {
                failed.incrementAndGet();
                return CompletableFuture.failedFuture(new RejectedExecutionException(
                        "异步延迟任务队列已满, 任务: " + task.taskName));
            }
            delayedTasks.add(task);
        }
        try {
            scheduleTimer(task, () -> submit(task, timeoutMillis), Math.max(0L, delayMillis));
        } catch (Throwable throwable) {
            task.future.completeExceptionally(throwable);
        }
        return task.future;
    }

    private void scheduleTimer(PrioritizedTask<?> task, Runnable action, long delayMillis) {
        ScheduledFuture<?> timer = timeoutExecutor.schedule(action, delayMillis, TimeUnit.MILLISECONDS);
        task.future.whenComplete((_, _) -> {
            if (timer.cancel(false) && timeoutExecutor instanceof ScheduledThreadPoolExecutor pool
                    && !pool.getRemoveOnCancelPolicy() && timer instanceof Runnable runnable) {
                pool.remove(runnable);
            }
        });
    }

    private boolean asyncQueueFull() {
        int workers = executor.getMaximumPoolSize();
        return tasks.size() >= (long) workers + maxQueuedTasks
                || executor.getQueue().size() >= maxQueuedTasks && executor.getActiveCount() >= workers;
    }

    public AsyncTaskSnapshot snapshot() {
        return new AsyncTaskSnapshot(
                submitted.get(),
                completed.get(),
                failed.get(),
                timedOut.get(),
                activeTasks.get(),
                executor.getQueue().size()
        );
    }

    public void shutdown(long timeoutMillis) {
        shutdownGracefully(timeoutMillis, TimeUnit.MILLISECONDS);
    }

    public boolean shutdownGracefully(long timeout, TimeUnit unit) {
        Objects.requireNonNull(unit, "unit");
        long timeoutNanos = Math.max(1L, unit.toNanos(timeout));
        long deadline = System.nanoTime() + timeoutNanos;
        List<PrioritizedTask<?>> delayed;
        synchronized (admissionLock) {
            acceptingTasks = false;
            delayed = List.copyOf(delayedTasks);
        }
        executor.shutdown();
        RejectedExecutionException shutdownFailure = new RejectedExecutionException("异步调度器正在关闭");
        delayed.forEach(task -> task.future.completeExceptionally(shutdownFailure));
        try {
            boolean executorTerminated = executor.awaitTermination(
                    Math.max(1L, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            finishShutdown(!executorTerminated, shutdownFailure);
            long remainingNanos = Math.max(1L, deadline - System.nanoTime());
            boolean timeoutExecutorTerminated = timeoutExecutor.awaitTermination(remainingNanos, TimeUnit.NANOSECONDS);
            return executorTerminated && timeoutExecutorTerminated;
        } catch (InterruptedException exception) {
            finishShutdown(true, shutdownFailure);
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void finishShutdown(boolean force, RejectedExecutionException failure) {
        if (force) {
            forcedShutdown = true;
            executor.shutdownNow();
        }
        timeoutExecutor.shutdownNow();
        List<PrioritizedTask<?>> unfinished;
        synchronized (admissionLock) {
            unfinished = List.copyOf(tasks);
        }
        unfinished.forEach(task -> task.fail(failure));
        synchronized (admissionLock) {
            tasks.clear();
            delayedTasks.clear();
        }
    }

    @Override
    public void close() {
        shutdown(defaultTimeoutMillis);
    }

    private void recordPerformance(String taskName, long durationNanos, boolean success) {
        if (performanceMonitor != null) {
            performanceMonitor.record(taskName, durationNanos, success);
        }
    }

    private String safeTaskName(String taskName) {
        return taskName == null || taskName.isBlank() ? "未知" : taskName.trim();
    }

    private final class PrioritizedTask<T> implements Runnable, Comparable<PrioritizedTask<?>> {

        private final String taskName;
        private final TaskPriority priority;
        private final CompletableFuture<T> future = new CompletableFuture<>();
        private final FutureTask<Void> worker;
        private long sequence;
        private volatile Thread submittingThread;
        private volatile boolean started;

        private PrioritizedTask(String taskName, TaskPriority priority, Supplier<T> supplier) {
            this.taskName = safeTaskName(taskName);
            this.priority = priority == null ? TaskPriority.NORMAL : priority;
            this.worker = new FutureTask<>(() -> execute(supplier), null);
            future.whenComplete((_, _) -> release());
        }

        private void enqueue() {
            submittingThread = Thread.currentThread();
            try {
                executor.execute(this);
            } finally {
                submittingThread = null;
            }
        }

        @Override
        public void run() {
            if (Thread.currentThread() == submittingThread) {
                throw new RejectedExecutionException("异步任务不可在提交线程执行: " + taskName);
            }
            started = true;
            try {
                worker.run();
            } finally {
                synchronized (admissionLock) {
                    tasks.remove(this);
                }
            }
        }

        private void execute(Supplier<T> supplier) {
            long startedAt = System.nanoTime();
            try {
                if (future.isDone()) {
                    return;
                }
                if (forcedShutdown) {
                    fail(new RejectedExecutionException("异步调度器正在关闭"));
                    return;
                }
                T value = supplier.get();
                if (forcedShutdown) {
                    fail(new RejectedExecutionException("异步调度器正在关闭"));
                } else if (future.complete(value)) {
                    completed.incrementAndGet();
                    recordPerformance("async-task:" + taskName, System.nanoTime() - startedAt, true);
                }
            } catch (Throwable throwable) {
                if (future.completeExceptionally(throwable)) {
                    failed.incrementAndGet();
                    recordPerformance("async-task:" + taskName, System.nanoTime() - startedAt, false);
                }
            }
        }

        private void release() {
            if (!started) {
                synchronized (admissionLock) {
                    if (sequence == 0L) {
                        delayedTasks.remove(this);
                        return;
                    }
                    tasks.remove(this);
                }
                executor.remove(this);
            }
            activeTasks.decrementAndGet();
        }

        private void fail(Throwable throwable) {
            if (future.completeExceptionally(throwable)) {
                failed.incrementAndGet();
                worker.cancel(true);
            }
        }

        private void timeOut() {
            if (future.isDone()) {
                return;
            }
            timedOut.incrementAndGet();
            if (future.completeExceptionally(new TimeoutException("异步任务超时: " + taskName))) {
                worker.cancel(true);
            } else {
                timedOut.decrementAndGet();
            }
        }

        @Override
        public int compareTo(PrioritizedTask<?> other) {
            if (other == null) {
                return -1;
            }
            int priorityCompare = Integer.compare(priority.sortOrder(), other.priority.sortOrder());
            if (priorityCompare != 0) {
                return priorityCompare;
            }
            return Long.compare(sequence, other.sequence);
        }
    }

    private static final class NamedThreadFactory implements ThreadFactory {

        private final String prefix;
        private final AtomicInteger counter = new AtomicInteger();
        private final boolean virtual;

        private NamedThreadFactory(String prefix) {
            this(prefix, false);
        }

        private NamedThreadFactory(String prefix, boolean virtual) {
            this.prefix = prefix == null || prefix.isBlank() ? "emaki-async" : prefix;
            this.virtual = virtual;
        }

        @Override
        public Thread newThread(Runnable runnable) {
            if (virtual) {
                return Thread.ofVirtual()
                        .name(prefix + "-vt-" + counter.incrementAndGet())
                        .unstarted(runnable);
            }
            Thread thread = new Thread(runnable, prefix + "-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }
    }
}
