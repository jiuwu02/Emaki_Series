package emaki.jiuwu.craft.team.registry;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import emaki.jiuwu.craft.team.api.TeamMemberView;
import emaki.jiuwu.craft.team.api.TeamSnapshot;
import emaki.jiuwu.craft.team.domain.NameRules;
import emaki.jiuwu.craft.team.domain.TeamInvite;
import emaki.jiuwu.craft.team.domain.TeamMember;
import emaki.jiuwu.craft.team.domain.TeamRecord;

public final class TeamRegistry {

    private final Map<UUID, TeamRecord> teams = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> teamByPlayer = new ConcurrentHashMap<>();
    private final Map<String, UUID> teamByNormalizedName = new ConcurrentHashMap<>();
    private final Map<UUID, TeamInvite> invites = new ConcurrentHashMap<>();
    private final Map<UUID, Set<UUID>> inviteIdsByTarget = new ConcurrentHashMap<>();

    public Collection<TeamRecord> teams() {
        return teams.values();
    }

    public TeamRecord team(UUID teamId) {
        return teamId == null ? null : teams.get(teamId);
    }

    public TeamRecord teamByName(String name) {
        UUID teamId = teamByNormalizedName.get(NameRules.normalize(name));
        return teamId == null ? null : teams.get(teamId);
    }

    public UUID teamIdOf(UUID player) {
        return player == null ? null : teamByPlayer.get(player);
    }

    public TeamRecord teamOf(UUID player) {
        UUID teamId = teamIdOf(player);
        return teamId == null ? null : teams.get(teamId);
    }

    public void register(TeamRecord team) {
        teams.put(team.id(), team);
        teamByNormalizedName.put(team.normalizedName(), team.id());
        for (TeamMember member : team.members()) {
            teamByPlayer.put(member.playerId(), team.id());
        }
    }

    public void refreshTeam(TeamRecord team) {
        TeamRecord previous = teams.put(team.id(), team);
        if (previous != null && !previous.normalizedName().equals(team.normalizedName())) {
            teamByNormalizedName.remove(previous.normalizedName(), team.id());
        }
        teamByNormalizedName.put(team.normalizedName(), team.id());
        if (previous != null) {
            for (TeamMember member : previous.members()) {
                if (!team.contains(member.playerId())) {
                    teamByPlayer.remove(member.playerId(), team.id());
                }
            }
        }
        for (TeamMember member : team.members()) {
            teamByPlayer.put(member.playerId(), team.id());
        }
    }

    public void unregister(UUID teamId) {
        TeamRecord team = teams.remove(teamId);
        if (team == null) {
            return;
        }
        teamByNormalizedName.remove(team.normalizedName(), teamId);
        for (TeamMember member : team.members()) {
            teamByPlayer.remove(member.playerId(), teamId);
        }
        List<UUID> drop = new ArrayList<>();
        for (TeamInvite invite : invites.values()) {
            if (invite.teamId().equals(teamId)) {
                drop.add(invite.id());
            }
        }
        drop.forEach(this::removeInvite);
    }

    public void bind(UUID player, UUID teamId) {
        teamByPlayer.put(player, teamId);
    }

    public void unbind(UUID player, UUID teamId) {
        teamByPlayer.remove(player, teamId);
    }

    public void reindexName(TeamRecord team, String oldNormalizedName) {
        teamByNormalizedName.remove(oldNormalizedName, team.id());
        teamByNormalizedName.put(team.normalizedName(), team.id());
    }

    public void addInvite(TeamInvite invite) {
        invites.put(invite.id(), invite);
        inviteIdsByTarget.computeIfAbsent(invite.to(), key -> ConcurrentHashMap.newKeySet()).add(invite.id());
    }

    public Collection<TeamInvite> invitesSnapshot() {
        return List.copyOf(invites.values());
    }

    public TeamInvite invite(UUID inviteId) {
        return inviteId == null ? null : invites.get(inviteId);
    }

    public void removeInvite(UUID inviteId) {
        TeamInvite invite = invites.remove(inviteId);
        if (invite == null) {
            return;
        }
        Set<UUID> ids = inviteIdsByTarget.get(invite.to());
        if (ids != null) {
            ids.remove(inviteId);
            if (ids.isEmpty()) {
                inviteIdsByTarget.remove(invite.to(), ids);
            }
        }
    }

    public List<TeamInvite> pendingInvitesFor(UUID target, TeamInvite.Type type) {
        Set<UUID> ids = inviteIdsByTarget.get(target);
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<TeamInvite> result = new ArrayList<>();
        for (UUID id : ids) {
            TeamInvite invite = invites.get(id);
            if (invite != null && invite.type() == type) {
                result.add(invite);
            }
        }
        return result;
    }

    public List<TeamInvite> pendingForTeam(UUID teamId, TeamInvite.Type type) {
        List<TeamInvite> result = new ArrayList<>();
        for (TeamInvite invite : invites.values()) {
            if (invite.teamId().equals(teamId) && invite.type() == type) {
                result.add(invite);
            }
        }
        return result;
    }

    public List<TeamInvite> expireInvites(long now) {
        List<TeamInvite> expired = new ArrayList<>();
        for (TeamInvite invite : invites.values()) {
            if (invite.isExpired(now)) {
                expired.add(invite);
            }
        }
        expired.forEach(invite -> removeInvite(invite.id()));
        return expired;
    }

    public void clearInvitesFor(UUID player, TeamInvite.Type type) {
        for (TeamInvite invite : pendingInvitesFor(player, type)) {
            removeInvite(invite.id());
        }
    }

    public TeamSnapshot snapshot(TeamRecord team, Predicate<UUID> online) {
        List<TeamMemberView> views = new ArrayList<>(team.size());
        for (TeamMember member : team.members()) {
            views.add(new TeamMemberView(member.playerId(), member.name(), member.roleId(),
                    member.joinedAt(), online.test(member.playerId()), member.contribution()));
        }
        return new TeamSnapshot(team.id(), team.name(), team.leaderId(), team.maxMembers(),
                team.joinMode(), team.version(), List.copyOf(views));
    }

    public void clear() {
        teams.clear();
        teamByPlayer.clear();
        teamByNormalizedName.clear();
        invites.clear();
        inviteIdsByTarget.clear();
    }
}
