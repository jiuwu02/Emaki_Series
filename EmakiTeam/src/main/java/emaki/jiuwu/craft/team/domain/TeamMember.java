package emaki.jiuwu.craft.team.domain;

import java.util.UUID;

public record TeamMember(UUID playerId, String name, String roleId, long joinedAt) {

    public TeamMember withName(String newName) {
        return new TeamMember(playerId, newName == null ? name : newName, roleId, joinedAt);
    }

    public TeamMember withRole(String newRole) {
        return new TeamMember(playerId, name, newRole, joinedAt);
    }
}
