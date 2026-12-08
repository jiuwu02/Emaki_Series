package emaki.jiuwu.craft.dungeon.flow;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Bukkit;

public final class MobDeathDeduplicator {

    private static final long WINDOW_TICKS = 2L;
    private static final int PRUNE_THRESHOLD = 256;

    private final Map<UUID, Long> seen = new ConcurrentHashMap<>();

    public boolean accept(UUID entityId) {
        if (entityId == null) {
            return false;
        }
        long now = Bukkit.getCurrentTick();
        Long previous = seen.get(entityId);
        if (previous != null && now - previous <= WINDOW_TICKS) {
            return false;
        }
        seen.put(entityId, now);
        if (seen.size() > PRUNE_THRESHOLD) {
            seen.entrySet().removeIf(entry -> now - entry.getValue() > WINDOW_TICKS);
        }
        return true;
    }

    public void forget(UUID entityId) {
        if (entityId != null) {
            seen.remove(entityId);
        }
    }
}
