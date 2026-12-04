package emaki.jiuwu.craft.chat.routing;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import emaki.jiuwu.craft.team.api.EmakiTeamApi;
import emaki.jiuwu.craft.team.api.TeamMemberView;

/**
 * 基于 EmakiTeam 的队伍成员查询。
 *
 * <p>本类引用 EmakiTeamApi，仅在检测到 EmakiTeam 已启用时才实例化（类加载隔离）；未安装
 * EmakiTeam 的服务器绝不能触达本类，否则会 {@code NoClassDefFoundError}。</p>
 */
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
