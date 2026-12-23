package emaki.jiuwu.craft.structure.spawn;

import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.structure.EmakiStructurePlugin;
import org.bukkit.Location;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Supplier;
import java.util.logging.Level;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import java.util.Map;

public final class SpawnQueue implements Runnable {

    private record Entry(Location location, SpawnAction action) {
    }

    private final EmakiStructurePlugin plugin;
    private final EmakiScheduling dispatcher;
    private final Supplier<Integer> batchPerTick;
    private final Deque<Entry> queue = new ArrayDeque<>();

    private TaskToken token;
    private volatile boolean closed;

    public SpawnQueue(EmakiStructurePlugin plugin,
            EmakiScheduling dispatcher,
            Supplier<Integer> batchPerTick) {
        this.plugin = plugin;
        this.dispatcher = dispatcher;
        this.batchPerTick = batchPerTick;
    }

    public void start() {
        synchronized (queue) {
            if (queue.isEmpty()) {
                return;
            }
        }
        synchronized (this) {
            if (closed || (token != null && !token.cancelled())) {
                return;
            }
            TaskToken scheduled = dispatcher.runGlobalTimer(plugin, this, 1L, 1L);
            token = scheduled.cancelled() ? null : scheduled;
        }
    }

    public void submit(Location location, SpawnAction action) {
        synchronized (queue) {
            if (closed) {
                return;
            }
            queue.addLast(new Entry(location, action));
        }
        start();
    }

    @Override
    public void run() {
        synchronized (this) {
            if (closed || token == null) {
                return;
            }
        }
        int budget = Math.max(1, batchPerTick.get());
        while (budget > 0) {
            Entry entry;
            synchronized (queue) {
                entry = queue.poll();
            }
            if (entry == null) {
                stopIfIdle();
                return;
            }
            budget--;
            dispatch(entry);
        }
        stopIfIdle();
    }

    private void stopIfIdle() {
        TaskToken current;
        synchronized (queue) {
            if (!queue.isEmpty()) {
                return;
            }
            synchronized (this) {
                if (closed || token == null) {
                    return;
                }
                current = token;
                token = null;
            }
        }
        current.cancel();
    }

    private void dispatch(Entry entry) {
        try {
            TaskToken submitted = dispatcher.runAtLocation(plugin, entry.location(), () -> execute(entry));
            if (submitted == null || submitted.cancelled()) {
                LogTags.send(plugin, null, Level.WARNING, "spawn.batch_submit_failed", Map.of("x", entry.location().getBlockX(), "y", entry.location().getBlockY(), "z", entry.location().getBlockZ()));
            }
        } catch (RuntimeException exception) {
            LogTags.send(plugin, null, Level.WARNING, "spawn.batch_submit_error", Map.of(), exception);
        }
    }

    private void execute(Entry entry) {
        try {
            entry.action().run();
        } catch (LinkageError error) {
            LogTags.send(plugin, null, Level.WARNING, "spawn.soft_dependency_entry_unavailable", Map.of("error", error.getMessage()));
        } catch (RuntimeException exception) {
            LogTags.send(plugin, null, Level.WARNING, "spawn.execution_error", Map.of(), exception);
        }
    }

    public int pendingCount() {
        synchronized (queue) {
            return queue.size();
        }
    }

    public void close() {
        TaskToken current;
        synchronized (this) {
            closed = true;
            current = token;
            token = null;
        }
        if (current != null) {
            current.cancel();
        }
        synchronized (queue) {
            queue.clear();
        }
    }
}
