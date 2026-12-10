package emaki.jiuwu.craft.chat.apiimpl;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import emaki.jiuwu.craft.chat.api.session.ChatScope;
import emaki.jiuwu.craft.chat.api.session.ChatSessionView;

public final class DynamicSessionRegistry {

    public record DynamicSession(String chatId, String display, ChatScope scope, Set<UUID> members) {

        public DynamicSession {
            display = display == null || display.isBlank() ? chatId : display;
            members = new LinkedHashSet<>(members == null ? Set.of() : members);
        }

        public ChatSessionView toSessionView(int onlineReceivers, long queued, int listeners, int tasks) {
            return new ChatSessionView(chatId, display, scope.type(), scope.value(),
                    true, false, onlineReceivers, queued, listeners, tasks);
        }
    }

    private final ConcurrentMap<String, DynamicSession> sessions = new ConcurrentHashMap<>();

    public DynamicSession get(String chatId) {
        return chatId == null ? null : sessions.get(chatId);
    }

    public boolean contains(String chatId) {
        return chatId != null && sessions.containsKey(chatId);
    }

    public Map<String, DynamicSession> snapshot() {
        return Map.copyOf(sessions);
    }

    public boolean register(String chatId, String display, ChatScope scope) {
        if (chatId == null || chatId.isBlank() || scope == null) {
            return false;
        }
        return sessions.putIfAbsent(chatId, new DynamicSession(chatId, display, scope, Set.of())) == null;
    }

    public DynamicSession unregister(String chatId) {
        return chatId == null ? null : sessions.remove(chatId);
    }

    public int addMembers(String chatId, Collection<UUID> playerIds) {
        DynamicSession session = get(chatId);
        if (session == null || playerIds == null) {
            return -1;
        }
        int added = 0;
        Set<UUID> members = session.members();
        synchronized (members) {
            for (UUID playerId : playerIds) {
                if (playerId != null && members.add(playerId)) {
                    added++;
                }
            }
        }
        return added;
    }

    public int removeMembers(String chatId, Collection<UUID> playerIds) {
        DynamicSession session = get(chatId);
        if (session == null || playerIds == null) {
            return -1;
        }
        int removed = 0;
        Set<UUID> members = session.members();
        synchronized (members) {
            for (UUID playerId : playerIds) {
                if (playerId != null && members.remove(playerId)) {
                    removed++;
                }
            }
        }
        return removed;
    }

    public Set<UUID> membersOf(String chatId) {
        DynamicSession session = get(chatId);
        if (session == null) {
            return Set.of();
        }
        Set<UUID> members = session.members();
        synchronized (members) {
            return Set.copyOf(members);
        }
    }

    public void clear() {
        sessions.clear();
    }
}
