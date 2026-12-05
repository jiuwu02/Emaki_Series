package emaki.jiuwu.craft.dungeon.editor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class PlayerDomain {

    public enum Kind {
        MAIN,
        EDITING,
        PREVIEWING
    }

    public record State(Kind kind, String dungeonId, String worldName, String editWorldName) {

        public static final State MAIN = new State(Kind.MAIN, null, null, null);

        public boolean is(Kind expected) {
            return kind == expected;
        }

        public boolean hasEditor() {
            return kind != Kind.MAIN;
        }
    }

    private final Map<UUID, State> domains = new ConcurrentHashMap<>();

    public State of(UUID playerId) {
        return playerId == null ? State.MAIN : domains.getOrDefault(playerId, State.MAIN);
    }

    public boolean hasEditor(UUID playerId) {
        return of(playerId).hasEditor();
    }

    public boolean editing(UUID playerId, String dungeonId) {
        State state = of(playerId);
        return state.hasEditor() && state.dungeonId() != null && state.dungeonId().equals(dungeonId);
    }

    public boolean enterEditing(UUID playerId, String dungeonId, String worldName) {
        if (playerId == null || dungeonId == null || worldName == null) {
            return false;
        }
        Boolean[] ok = new Boolean[1];
        domains.compute(playerId, (key, current) -> {
            if (current != null && current.hasEditor()) {
                ok[0] = false;
                return current;
            }
            ok[0] = true;
            return new State(Kind.EDITING, dungeonId, worldName, worldName);
        });
        return Boolean.TRUE.equals(ok[0]);
    }

    public boolean toPreview(UUID playerId, String previewWorld) {
        if (playerId == null || previewWorld == null) {
            return false;
        }
        Boolean[] ok = new Boolean[1];
        domains.compute(playerId, (key, current) -> {
            if (current == null || !current.is(Kind.EDITING)) {
                ok[0] = false;
                return current;
            }
            ok[0] = true;
            return new State(Kind.PREVIEWING, current.dungeonId(), previewWorld, current.editWorldName());
        });
        return Boolean.TRUE.equals(ok[0]);
    }

    public boolean fromPreview(UUID playerId) {
        if (playerId == null) {
            return false;
        }
        Boolean[] ok = new Boolean[1];
        domains.compute(playerId, (key, current) -> {
            if (current == null || !current.is(Kind.PREVIEWING)) {
                ok[0] = false;
                return current;
            }
            ok[0] = true;
            return new State(Kind.EDITING, current.dungeonId(), current.editWorldName(),
                    current.editWorldName());
        });
        return Boolean.TRUE.equals(ok[0]);
    }

    public State leave(UUID playerId) {
        if (playerId == null) {
            return State.MAIN;
        }
        State[] before = new State[1];
        domains.computeIfPresent(playerId, (key, current) -> {
            before[0] = current;
            return null;
        });
        return before[0] == null ? State.MAIN : before[0];
    }

    public boolean previewingIn(UUID playerId, String worldName) {
        State state = of(playerId);
        return state.is(Kind.PREVIEWING) && worldName != null && worldName.equals(state.worldName());
    }

    public void clear() {
        domains.clear();
    }
}
