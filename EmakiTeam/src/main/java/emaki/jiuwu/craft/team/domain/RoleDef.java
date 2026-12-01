package emaki.jiuwu.craft.team.domain;

import java.util.Set;

public record RoleDef(String id, String display, int priority, Set<String> actions) {

    public RoleDef {
        actions = actions == null ? Set.of() : Set.copyOf(actions);
    }
}
