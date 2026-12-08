package emaki.jiuwu.craft.dungeon.flow;

import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;

public interface PlayerStateHook {

    void onPlayerDeath(DungeonInstance instance, DeathContext context);

    record DeathContext(java.util.UUID playerId, String cause, String killer, String killerType,
            String killerMobId, String killerSource, String x, String y, String z, String world,
            String lastDamage) {
    }
}
