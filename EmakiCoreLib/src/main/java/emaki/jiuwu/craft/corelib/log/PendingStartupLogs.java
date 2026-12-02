package emaki.jiuwu.craft.corelib.log;

import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import emaki.jiuwu.craft.corelib.text.LogMessages;

public final class PendingStartupLogs {

    private record Entry(LogTagType tag, String key, Map<String, ?> replacements) {
    }

    private static final Map<String, Queue<Entry>> PENDING = new ConcurrentHashMap<>();

    private PendingStartupLogs() {
    }

    public static void offer(String pluginName, LogTagType tag, String key, Map<String, ?> replacements) {
        if (pluginName == null) {
            return;
        }
        PENDING.computeIfAbsent(pluginName, ignored -> new ConcurrentLinkedQueue<>())
                .add(new Entry(tag, key, replacements));
    }

    public static void flush(String pluginName, LogMessages messages) {
        if (pluginName == null || messages == null) {
            return;
        }
        Queue<Entry> queue = PENDING.remove(pluginName);
        if (queue == null) {
            return;
        }
        for (Entry entry : queue) {
            messages.info(entry.tag(), entry.key(), entry.replacements());
        }
    }
}
