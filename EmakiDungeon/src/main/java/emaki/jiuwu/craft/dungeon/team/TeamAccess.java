package emaki.jiuwu.craft.dungeon.team;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import emaki.jiuwu.craft.team.api.EmakiTeamApi;
import emaki.jiuwu.craft.team.api.Result;
import emaki.jiuwu.craft.team.api.TeamApi;
import emaki.jiuwu.craft.team.api.TeamErrorCodes;
import emaki.jiuwu.craft.team.api.TeamMemberView;
import emaki.jiuwu.craft.team.api.TeamQueryApi;
import emaki.jiuwu.craft.team.api.TeamSnapshot;

public final class TeamAccess {

    private static final int NAME_ATTEMPTS = 5;

    private TeamAccess() {
    }

    public static TeamSnapshot of(UUID playerId) {
        TeamQueryApi teams = EmakiTeamApi.bridge();
        return teams == null || playerId == null
                ? TeamSnapshot.empty() : teams.snapshotOf(playerId);
    }

    public static TeamSnapshot byId(UUID teamId) {
        TeamQueryApi teams = EmakiTeamApi.bridge();
        return teams == null || teamId == null
                ? TeamSnapshot.empty() : teams.snapshotById(teamId);
    }

    public static List<UUID> memberIds(TeamSnapshot team) {
        List<UUID> ids = new ArrayList<>(team.members().size());
        for (TeamMemberView member : team.members()) {
            ids.add(member.playerId());
        }
        return ids;
    }

    public static String nameOf(TeamSnapshot team, UUID playerId) {
        for (TeamMemberView member : team.members()) {
            if (member.playerId().equals(playerId)) {
                return member.name();
            }
        }
        return String.valueOf(playerId);
    }

    public static boolean contains(TeamSnapshot team, UUID playerId) {
        for (TeamMemberView member : team.members()) {
            if (member.playerId().equals(playerId)) {
                return true;
            }
        }
        return false;
    }

    public static Result<TeamSnapshot> createTeam(UUID leaderId, String baseName) {
        TeamApi teams = EmakiTeamApi.bridge();
        if (teams == null) {
            return Result.err(TeamErrorCodes.TEAM_BUSY, "");
        }
        Result<TeamSnapshot> result = teams.createTeam(leaderId, baseName);
        for (int attempt = 2;
                attempt <= NAME_ATTEMPTS
                        && TeamErrorCodes.TEAM_NAME_TAKEN.equals(result.code());
                attempt++) {
            result = teams.createTeam(leaderId, baseName + "-" + attempt);
        }
        return result;
    }
}
