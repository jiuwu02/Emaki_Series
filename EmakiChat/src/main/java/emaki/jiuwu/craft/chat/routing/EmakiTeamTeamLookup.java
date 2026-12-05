package emaki.jiuwu.craft.chat.routing;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import emaki.jiuwu.craft.team.api.EmakiTeamApi;
import emaki.jiuwu.craft.team.api.TeamMemberView;

public final class EmakiTeamTeamLookup implements TeamLookup {

    @Override
    public boolean available() {
        return EmakiTeamApi.available();
    }

    @Override
    public Set<UUID> teammates(UUID player) {
        EmakiTeamApi.Bridge bridge = EmakiTeamApi.bridge();
        if (bridge == null) {
            return Set.of();
        }
        Set<UUID> result = new HashSet<>();
        for (TeamMemberView member : bridge.onlineMembersOfPlayer(player)) {
            result.add(member.playerId());
        }
        return result;
    }
}
