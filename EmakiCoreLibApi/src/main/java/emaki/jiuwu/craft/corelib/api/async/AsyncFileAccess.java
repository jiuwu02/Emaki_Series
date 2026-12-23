package emaki.jiuwu.craft.corelib.api.async;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

/** Public access contract for asynchronous file scopes owned by CoreLib. */
public interface AsyncFileAccess {

    FileScope defaultScope();

    FileScope openScope(@Nullable String ownerName);

    interface DrainResult {
        boolean drained();
        int pendingOperations();
        List<Throwable> failures();

        static DrainResult of(boolean drained, int pendingOperations, List<Throwable> failures) {
            return new Snapshot(drained, pendingOperations, failures);
        }

        record Snapshot(boolean drained, int pendingOperations, List<Throwable> failures) implements DrainResult {
            public Snapshot {
                failures = failures == null ? List.of() : List.copyOf(failures);
            }
        }
    }

    interface FileScope {
        String ownerName();
        <T> CompletableFuture<T> read(@Nullable String taskName, Supplier<T> action);
        <T> CompletableFuture<T> read(@Nullable Path path, @Nullable String taskName, Supplier<T> action);
        CompletableFuture<Void> write(@Nullable Path path, @Nullable String taskName, Runnable action);
        CompletableFuture<Void> waitForIdle();
        int pendingOperationCount();
        boolean acceptingOperations();
        DrainResult sealAndDrain(long timeout, TimeUnit unit);
    }
}
