package emaki.jiuwu.craft.dungeon.orchestration;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class EnterQueue {

    private final Map<String, Lanes> lanes = new HashMap<>();

    public synchronized boolean enqueue(String dungeonId, UUID partyId, boolean priority) {
        if (dungeonId == null || partyId == null) {
            return false;
        }
        Lanes lane = lanes.computeIfAbsent(dungeonId, ignored -> new Lanes());
        if (lane.priority.contains(partyId) || lane.normal.contains(partyId)) {
            return false;
        }
        (priority ? lane.priority : lane.normal).addLast(partyId);
        return true;
    }

    public synchronized UUID peek(String dungeonId) {
        Lanes lane = dungeonId == null ? null : lanes.get(dungeonId);
        if (lane == null) {
            return null;
        }
        UUID head = lane.priority.peekFirst();
        return head != null ? head : lane.normal.peekFirst();
    }

    public synchronized boolean remove(String dungeonId, UUID partyId) {
        Lanes lane = dungeonId == null ? null : lanes.get(dungeonId);
        if (lane == null || partyId == null) {
            return false;
        }
        boolean removed = lane.priority.remove(partyId) | lane.normal.remove(partyId);
        if (lane.priority.isEmpty() && lane.normal.isEmpty()) {
            lanes.remove(dungeonId);
        }
        return removed;
    }

    public synchronized boolean hasEntries(String dungeonId) {
        Lanes lane = dungeonId == null ? null : lanes.get(dungeonId);
        return lane != null && (!lane.priority.isEmpty() || !lane.normal.isEmpty());
    }

    public synchronized int position(String dungeonId, UUID partyId) {
        Lanes lane = dungeonId == null ? null : lanes.get(dungeonId);
        if (lane == null || partyId == null) {
            return -1;
        }
        int index = indexOf(lane.priority, partyId);
        if (index >= 0) {
            return index + 1;
        }
        index = indexOf(lane.normal, partyId);
        return index >= 0 ? lane.priority.size() + index + 1 : -1;
    }

    public synchronized int size(String dungeonId) {
        Lanes lane = dungeonId == null ? null : lanes.get(dungeonId);
        return lane == null ? 0 : lane.priority.size() + lane.normal.size();
    }

    public synchronized List<String> dungeonIds() {
        return new ArrayList<>(lanes.keySet());
    }

    public synchronized void clear() {
        lanes.clear();
    }

    private static int indexOf(Deque<UUID> lane, UUID partyId) {
        int index = 0;
        for (UUID queued : lane) {
            if (queued.equals(partyId)) {
                return index;
            }
            index++;
        }
        return -1;
    }

    private static final class Lanes {

        private final Deque<UUID> priority = new ArrayDeque<>();
        private final Deque<UUID> normal = new ArrayDeque<>();
    }
}
