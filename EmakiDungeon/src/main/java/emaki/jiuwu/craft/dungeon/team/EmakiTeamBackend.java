package emaki.jiuwu.craft.dungeon.team;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import emaki.jiuwu.craft.dungeon.party.PartyError;
import emaki.jiuwu.craft.dungeon.party.PartyResult;
import emaki.jiuwu.craft.dungeon.party.PartyView;
import emaki.jiuwu.craft.team.api.EmakiTeamApi;
import emaki.jiuwu.craft.team.api.Result;
import emaki.jiuwu.craft.team.api.TeamApi;
import emaki.jiuwu.craft.team.api.TeamErrorCodes;
import emaki.jiuwu.craft.team.api.TeamMemberView;
import emaki.jiuwu.craft.team.api.TeamQueryApi;
import emaki.jiuwu.craft.team.api.TeamSnapshot;

final class EmakiTeamBackend implements TeamBackend {

    static final String ID = "emakiteam";

    private static final int NAME_ATTEMPTS = 5;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean available() {
        return EmakiTeamApi.bridge() != null;
    }

    @Override
    public PartyView of(UUID playerId) {
        TeamQueryApi teams = EmakiTeamApi.bridge();
        return teams == null || playerId == null
                ? PartyView.empty() : viewOf(teams.snapshotOf(playerId));
    }

    @Override
    public PartyView byId(UUID teamId) {
        TeamQueryApi teams = EmakiTeamApi.bridge();
        return teams == null || teamId == null
                ? PartyView.empty() : viewOf(teams.snapshotById(teamId));
    }

    @Override
    public PartyResult createTeam(UUID leaderId, String baseName) {
        TeamApi teams = EmakiTeamApi.bridge();
        if (teams == null) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        PartyResult result = snapshotResult(teams.createTeam(leaderId, baseName));
        for (int attempt = 2;
                attempt <= NAME_ATTEMPTS && result.error() == PartyError.NAME_TAKEN;
                attempt++) {
            result = snapshotResult(teams.createTeam(leaderId, baseName + "-" + attempt));
        }
        return result;
    }

    @Override
    public PartyResult invite(UUID caller, UUID target) {
        TeamApi teams = EmakiTeamApi.bridge();
        return teams == null
                ? PartyResult.fail(PartyError.INTERNAL_ERROR)
                : snapshotResult(teams.invite(caller, target));
    }

    @Override
    public PartyResult kick(UUID caller, UUID target) {
        TeamApi teams = EmakiTeamApi.bridge();
        return teams == null
                ? PartyResult.fail(PartyError.INTERNAL_ERROR)
                : plainResult(teams.kick(caller, target));
    }

    @Override
    public PartyResult forceAddMember(UUID teamId, UUID playerId, String playerName) {
        TeamApi teams = EmakiTeamApi.bridge();
        return teams == null
                ? PartyResult.fail(PartyError.INTERNAL_ERROR)
                : snapshotResult(teams.forceAddMember(teamId, playerId, playerName));
    }

    @Override
    public PartyResult forceDisband(UUID teamId) {
        TeamApi teams = EmakiTeamApi.bridge();
        return teams == null
                ? PartyResult.fail(PartyError.INTERNAL_ERROR)
                : plainResult(teams.forceDisband(teamId));
    }

    @Override
    public boolean capabilityGap(String capability) {
        return false;
    }

    @Override
    public void close() {
    }

    private static PartyResult snapshotResult(Result<TeamSnapshot> result) {
        return result.isSuccess()
                ? PartyResult.ok(viewOf(result.value()))
                : PartyResult.fail(mapError(result.code()));
    }

    private static PartyResult plainResult(Result<?> result) {
        return result.isSuccess() ? PartyResult.ok() : PartyResult.fail(mapError(result.code()));
    }

    private static PartyView viewOf(TeamSnapshot snapshot) {
        if (snapshot == null || snapshot.isEmpty()) {
            return PartyView.empty();
        }
        List<PartyView.Member> members = new ArrayList<>(snapshot.members().size());
        for (TeamMemberView member : snapshot.members()) {
            members.add(new PartyView.Member(member.playerId(), member.name(), member.joinedAt()));
        }
        return new PartyView(snapshot.teamId(), snapshot.name(),
                snapshot.leaderId(), snapshot.maxMembers(), members);
    }

    private static PartyError mapError(String code) {
        return switch (code) {
            case TeamErrorCodes.ALREADY_IN_TEAM -> PartyError.ALREADY_IN_TEAM;
            case TeamErrorCodes.TARGET_IN_TEAM -> PartyError.TARGET_IN_TEAM;
            case TeamErrorCodes.TEAM_FULL -> PartyError.TEAM_FULL;
            case TeamErrorCodes.NOT_LEADER, TeamErrorCodes.ROLE_DENIED -> PartyError.NOT_LEADER;
            case TeamErrorCodes.NO_PERMISSION -> PartyError.NO_PERMISSION;
            case TeamErrorCodes.TARGET_OFFLINE -> PartyError.TARGET_OFFLINE;
            case TeamErrorCodes.TARGET_NOT_FOUND -> PartyError.TARGET_NOT_FOUND;
            case TeamErrorCodes.TARGET_IS_SELF -> PartyError.TARGET_IS_SELF;
            case TeamErrorCodes.NOT_IN_TEAM -> PartyError.NOT_IN_TEAM;
            case TeamErrorCodes.TEAM_NOT_FOUND -> PartyError.TEAM_NOT_FOUND;
            case TeamErrorCodes.TARGET_NOT_TEAMMATE -> PartyError.TARGET_NOT_TEAMMATE;
            case TeamErrorCodes.INVITE_PENDING -> PartyError.INVITE_PENDING;
            case TeamErrorCodes.TEAM_NAME_TAKEN -> PartyError.NAME_TAKEN;
            case TeamErrorCodes.TEAM_BUSY, TeamErrorCodes.STALE_SNAPSHOT -> PartyError.PARTY_BUSY;
            case TeamErrorCodes.MODE_FORBIDDEN -> PartyError.MODE_DENIED;
            default -> PartyError.INTERNAL_ERROR;
        };
    }
}
