package emaki.jiuwu.craft.dungeon.team;

import java.util.UUID;

public interface TeamLifecycleHook {

    void onMemberJoin(UUID teamId, UUID playerId);

    void onMemberLeave(UUID teamId, UUID playerId);

    void onTeamDisband(UUID teamId);
}
