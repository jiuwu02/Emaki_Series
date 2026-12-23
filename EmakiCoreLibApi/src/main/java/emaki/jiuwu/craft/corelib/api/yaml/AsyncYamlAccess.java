package emaki.jiuwu.craft.corelib.api.yaml;

import java.io.File;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import emaki.jiuwu.craft.corelib.api.async.AsyncFileAccess;

/** Public access contract for asynchronous YAML file operations. */
public interface AsyncYamlAccess {
    <T> CompletableFuture<T> read(String taskName, Supplier<T> action);
    CompletableFuture<YamlSection> load(File file);
    CompletableFuture<Void> save(File file, YamlSection section);
    CompletableFuture<Void> save(File file, Map<String, ?> values);
    CompletableFuture<Void> waitForIdle();
    AsyncFileAccess.DrainResult sealAndDrain(long timeout, TimeUnit unit);
    int pendingOperationCount();
}
