package emaki.jiuwu.craft.corelib.api.log;


import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.logging.Level;

import emaki.jiuwu.craft.corelib.api.text.MessageAccess;

public class PendingStartupLogs {

    private record Entry(LogTagType tag, String key, Map<String, ?> replacements,
            boolean warning, Throwable thrown) {
    }

    private static final Map<String, Queue<Entry>> PENDING = new ConcurrentHashMap<>();

    protected PendingStartupLogs() {
    }

    public static void offer(String pluginName, LogTagType tag, String key, Map<String, ?> replacements) {
        offer(pluginName, tag, key, replacements, false, null);
    }

    public static void offerWarning(String pluginName, LogTagType tag, String key,
            Map<String, ?> replacements) {
        offer(pluginName, tag, key, replacements, true, null);
    }

    public static void offerFailure(String pluginName, LogTagType tag, String key,
            Map<String, ?> replacements, Throwable thrown) {
        offer(pluginName, tag, key, replacements, true, thrown);
    }

    private static void offer(String pluginName, LogTagType tag, String key,
            Map<String, ?> replacements, boolean warning, Throwable thrown) {
        if (pluginName == null) {
            return;
        }
        PENDING.computeIfAbsent(pluginName, ignored -> new ConcurrentLinkedQueue<>())
                .add(new Entry(tag, key, replacements == null ? Map.of() : replacements, warning, thrown));
    }

    public static void flush(String pluginName, MessageAccess messages) {
        if (pluginName == null || messages == null) {
            return;
        }
        Queue<Entry> queue = PENDING.remove(pluginName);
        if (queue == null) {
            return;
        }
        for (Entry entry : queue) {
            if (entry.thrown() != null) {
                String text = messages.message(entry.key(), entry.replacements());
                LogTags.sendRaw(pluginName, entry.tag(),
                        entry.warning() ? Level.WARNING : Level.INFO, text, entry.thrown());
            } else if (entry.warning()) {
                messages.warning(entry.tag(), entry.key(), entry.replacements());
            } else {
                messages.info(entry.tag(), entry.key(), entry.replacements());
            }
        }
    }
}