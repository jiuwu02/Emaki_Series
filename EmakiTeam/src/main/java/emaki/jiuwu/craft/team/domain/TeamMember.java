package emaki.jiuwu.craft.team.domain;

import java.util.UUID;

public record TeamMember(UUID playerId, String name, String roleId, long joinedAt, long contribution) {

    public TeamMember(UUID playerId, String name, String roleId, long joinedAt) {
        this(playerId, name, roleId, joinedAt, 0L);
    }

    public TeamMember withName(String newName) {
        return new TeamMember(playerId, newName == null ? name : newName, roleId, joinedAt, contribution);
    }

    public TeamMember withRole(String newRole) {
        return new TeamMember(playerId, name, newRole, joinedAt, contribution);
    }

    public TeamMember withContribution(long newContribution) {
        return new TeamMember(playerId, name, roleId, joinedAt, newContribution);
    }
}
