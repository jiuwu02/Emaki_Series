package emaki.jiuwu.craft.team.bonus;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class OneShotMarks {

    private static final long WINDOW_MILLIS = 250L;

    private final Map<String, Long> marks = new ConcurrentHashMap<>();

    public boolean consume(UUID player, double amount) {
        long now = System.currentTimeMillis();
        purge(now);
        String key = player + ":" + amount;
        Long previous = marks.put(key, now + WINDOW_MILLIS);
        return previous == null || previous < now;
    }

    private void purge(long now) {
        if (marks.size() < 256) {
            return;
        }
        Iterator<Map.Entry<String, Long>> iterator = marks.entrySet().iterator();
        while (iterator.hasNext()) {
            if (iterator.next().getValue() < now) {
                iterator.remove();
            }
        }
    }
}
