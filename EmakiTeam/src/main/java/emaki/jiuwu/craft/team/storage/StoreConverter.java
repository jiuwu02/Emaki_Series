package emaki.jiuwu.craft.team.storage;

import java.util.Map;

import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.team.log.TeamLogTag;
import emaki.jiuwu.craft.team.domain.TeamInvite;
import emaki.jiuwu.craft.team.domain.TeamMember;
import emaki.jiuwu.craft.team.domain.TeamRecord;
import emaki.jiuwu.craft.team.registry.TeamRegistry;

public final class StoreConverter {

    public record Report(boolean success, int teams, int invites, int mismatches, String detail) {
    }

    private StoreConverter() {
    }

    public static Report convert(TeamStore source, TeamStore target, MessageService messages) {
        TeamRegistry staged = new TeamRegistry();
        source.loadInto(staged);
        if (!target.saveAll(staged)) {
            return new Report(false, 0, 0, 0, "write_failed");
        }
        TeamRegistry verify = new TeamRegistry();
        target.loadInto(verify);
        int mismatches = compare(staged, verify);
        Report report = new Report(mismatches == 0, staged.teams().size(), staged.invitesSnapshot().size(),
                mismatches, mismatches == 0 ? "ok" : "mismatch");
        if (mismatches != 0) {
            messages.warning(TeamLogTag.MIGRATE, "console.convert_mismatch", Map.of("count", mismatches));
        }
        return report;
    }

    private static int compare(TeamRegistry expected, TeamRegistry actual) {
        int mismatches = 0;
        for (TeamRecord team : expected.teams()) {
            TeamRecord other = actual.team(team.id());
            if (other == null || !sameTeam(team, other)) {
                mismatches++;
            }
        }
        for (TeamInvite invite : expected.invitesSnapshot()) {
            TeamInvite other = actual.invite(invite.id());
            if (other == null || !invite.equals(other)) {
                mismatches++;
            }
        }
        return mismatches;
    }

    private static boolean sameTeam(TeamRecord left, TeamRecord right) {
        if (!left.name().equals(right.name())
                || !left.leaderId().equals(right.leaderId())
                || left.maxMembers() != right.maxMembers()
                || left.joinMode() != right.joinMode()
                || left.inviteAll() != right.inviteAll()
                || left.teleportAll() != right.teleportAll()
                || left.version() != right.version()
                || left.size() != right.size()) {
            return false;
        }
        for (TeamMember member : left.members()) {
            TeamMember other = right.member(member.playerId());
            if (other == null || !member.equals(other)) {
                return false;
            }
        }
        return true;
    }
}
