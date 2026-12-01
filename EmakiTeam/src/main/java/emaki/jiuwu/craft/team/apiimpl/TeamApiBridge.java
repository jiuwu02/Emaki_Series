package emaki.jiuwu.craft.team.apiimpl;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import emaki.jiuwu.craft.team.api.EmakiTeamApi;
import emaki.jiuwu.craft.team.api.Result;
import emaki.jiuwu.craft.team.api.TeamJoinMode;
import emaki.jiuwu.craft.team.api.TeamMemberView;
import emaki.jiuwu.craft.team.api.TeamSettingsView;
import emaki.jiuwu.craft.team.api.TeamSnapshot;
import emaki.jiuwu.craft.team.api.TeleportRequestView;
import emaki.jiuwu.craft.team.service.TeamService;
import emaki.jiuwu.craft.team.service.TeleportService;

public final class TeamApiBridge implements EmakiTeamApi.Bridge {

    private final String runtimeVersion;
    private final TeamService teams;
    private final TeleportService teleports;

    public TeamApiBridge(String runtimeVersion, TeamService teams, TeleportService teleports) {
        this.runtimeVersion = runtimeVersion;
        this.teams = teams;
        this.teleports = teleports;
    }

    @Override
    public String runtimeVersion() {
        return runtimeVersion;
    }

    @Override
    public TeamSnapshot snapshotOf(UUID player) {
        return teams.snapshotOf(player);
    }

    @Override
    public TeamSnapshot snapshotById(UUID teamId) {
        return teams.snapshotById(teamId);
    }

    @Override
    public List<TeamMemberView> membersOf(UUID teamId) {
        return teams.snapshotById(teamId).members();
    }

    @Override
    public List<TeamMemberView> onlineMembersOf(UUID teamId) {
        return onlineOf(teams.snapshotById(teamId));
    }

    @Override
    public List<TeamMemberView> onlineMembersOfPlayer(UUID player) {
        return onlineOf(teams.snapshotOf(player));
    }

    private List<TeamMemberView> onlineOf(TeamSnapshot snapshot) {
        List<TeamMemberView> online = new ArrayList<>();
        for (TeamMemberView member : snapshot.members()) {
            if (member.online()) {
                online.add(member);
            }
        }
        return List.copyOf(online);
    }

    @Override
    public Result<TeamSnapshot> createTeam(UUID caller, String name) {
        return teams.createTeam(caller, name);
    }

    @Override
    public Result<TeamSnapshot> invite(UUID caller, UUID target) {
        return teams.invite(caller, target);
    }

    @Override
    public Result<TeamSnapshot> acceptInvite(UUID player, UUID inviter) {
        return teams.acceptInvite(player, inviter);
    }

    @Override
    public Result<Void> denyInvite(UUID player, UUID inviter) {
        return teams.denyInvite(player, inviter);
    }

    @Override
    public Result<Void> applyToTeam(UUID player, String teamName) {
        return teams.applyToTeam(player, teamName);
    }

    @Override
    public Result<TeamSnapshot> approveApply(UUID caller, UUID target) {
        return teams.approveApply(caller, target);
    }

    @Override
    public Result<Void> rejectApply(UUID caller, UUID target) {
        return teams.rejectApply(caller, target);
    }

    @Override
    public Result<TeamSnapshot> joinOpenTeam(UUID player, String teamName) {
        return teams.joinOpenTeam(player, teamName);
    }

    @Override
    public Result<Void> leaveTeam(UUID player) {
        return teams.leaveTeam(player);
    }

    @Override
    public Result<Void> kick(UUID caller, UUID target) {
        return teams.kick(caller, target);
    }

    @Override
    public Result<TeamSnapshot> transferLeadership(UUID caller, UUID target) {
        return teams.transferLeadership(caller, target);
    }

    @Override
    public Result<Void> disband(UUID caller, boolean confirmed) {
        return teams.disband(caller, confirmed);
    }

    @Override
    public Result<Void> setJoinMode(UUID caller, TeamJoinMode mode) {
        return teams.setJoinMode(caller, mode);
    }

    @Override
    public Result<Void> setInvitePermission(UUID caller, boolean allMembers) {
        return teams.setInvitePermission(caller, allMembers);
    }

    @Override
    public Result<Void> setTeleportPermission(UUID caller, boolean allMembers) {
        return teams.setTeleportPermission(caller, allMembers);
    }

    @Override
    public Result<Void> setRole(UUID caller, UUID target, String roleId) {
        return teams.setRole(caller, target, roleId);
    }

    @Override
    public Result<Void> setChatEnabled(UUID caller, boolean enabled) {
        return teams.setChatEnabled(caller, enabled);
    }

    @Override
    public Result<Void> setBonusEnabled(UUID caller, boolean enabled) {
        return teams.setBonusEnabled(caller, enabled);
    }

    @Override
    public Result<Void> setDisplayName(UUID caller, String displayName) {
        return teams.setDisplayName(caller, displayName);
    }

    @Override
    public TeamSettingsView settingsOf(UUID teamId) {
        return teams.settingsOf(teamId);
    }

    @Override
    public String roleOf(UUID player) {
        return teams.roleOf(player);
    }

    @Override
    public Result<TeamSnapshot> forceAddMember(UUID teamId, UUID player, String playerName) {
        return teams.forceAddMember(teamId, player, playerName);
    }

    @Override
    public Result<List<UUID>> forceDisband(UUID teamId) {
        return teams.forceDisband(teamId);
    }

    @Override
    public Result<Void> addContribution(UUID player, long amount) {
        return teams.addContribution(player, amount);
    }

    @Override
    public Result<TeleportRequestView> requestTo(UUID from, UUID target) {
        return teleports.requestTo(from, target);
    }

    @Override
    public Result<List<TeleportRequestView>> requestHere(UUID from) {
        return teleports.requestHere(from);
    }

    @Override
    public Result<TeleportRequestView> accept(UUID player, UUID requester) {
        return teleports.accept(player, requester);
    }

    @Override
    public Result<Void> reject(UUID player, UUID requester) {
        return teleports.reject(player, requester);
    }

    @Override
    public Result<Void> cancel(UUID requestId, UUID requester) {
        return teleports.cancel(requestId, requester);
    }

    @Override
    public List<TeleportRequestView> pendingOf(UUID player) {
        return teleports.pendingOf(player);
    }
}
