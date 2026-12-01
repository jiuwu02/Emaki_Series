package emaki.jiuwu.craft.team.integration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;

import emaki.jiuwu.craft.corelib.api.action.CoreActionSubject;
import emaki.jiuwu.craft.team.api.EmakiTeamApi;
import emaki.jiuwu.craft.team.api.TeamMemberView;
import emaki.jiuwu.craft.team.api.TeamSnapshot;

final class TeamLookup {

    private TeamLookup() {
    }

    static Player playerOf(CoreActionSubject subject) {
        Entity entity = subject == null ? null : subject.entityOrNull();
        return entity instanceof Player player ? player : null;
    }

    static Player anchorOf(Entity entity) {
        if (entity instanceof Player player) {
            return player;
        }
        if (entity instanceof Tameable tameable && tameable.getOwner() instanceof Player owner) {
            return owner;
        }
        if (entity instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter) {
            return shooter;
        }
        return null;
    }

    static TeamSnapshot snapshotOf(UUID playerId) {
        EmakiTeamApi.Bridge bridge = EmakiTeamApi.bridge();
        return bridge == null ? null : bridge.snapshotOf(playerId);
    }

    static TeamSnapshot snapshotById(UUID teamId) {
        EmakiTeamApi.Bridge bridge = EmakiTeamApi.bridge();
        return bridge == null ? null : bridge.snapshotById(teamId);
    }

    static List<TeamMemberView> ordered(TeamSnapshot snapshot) {
        List<TeamMemberView> members = new ArrayList<>(snapshot.members());
        members.sort(Comparator.comparing((TeamMemberView member) -> !member.playerId().equals(snapshot.leaderId()))
                .thenComparingLong(TeamMemberView::joinedAt));
        return members;
    }

    static boolean contains(TeamSnapshot snapshot, UUID playerId) {
        for (TeamMemberView member : snapshot.members()) {
            if (member.playerId().equals(playerId)) {
                return true;
            }
        }
        return false;
    }
}
