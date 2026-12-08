package emaki.jiuwu.craft.dungeon.flow;

public record MobOrigin(String spawnId, int waveIndex, String bossId) {

    public MobOrigin {
        spawnId = spawnId == null ? "" : spawnId;
        bossId = bossId == null ? "" : bossId;
    }

    public boolean boss() {
        return !bossId.isEmpty();
    }

    public boolean fromWave() {
        return waveIndex >= 0;
    }
}
