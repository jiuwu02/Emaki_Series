package emaki.jiuwu.craft.dungeon.flow;

import java.util.UUID;

public record MobDeathReport(UUID entityId, String mobId, String source, String mobType, String mobName,
        String level, UUID killerId, String killerType, String spawnId, String wave, boolean boss,
        String x, String y, String z, String drops) {

    public MobDeathReport {
        mobId = mobId == null ? "" : mobId;
        source = source == null ? "" : source;
        mobType = mobType == null ? "" : mobType;
        mobName = mobName == null ? "" : mobName;
        level = level == null ? "" : level;
        killerType = killerType == null ? "" : killerType;
        spawnId = spawnId == null ? "" : spawnId;
        wave = wave == null ? "" : wave;
        x = x == null ? "" : x;
        y = y == null ? "" : y;
        z = z == null ? "" : z;
        drops = drops == null ? "" : drops;
    }
}
