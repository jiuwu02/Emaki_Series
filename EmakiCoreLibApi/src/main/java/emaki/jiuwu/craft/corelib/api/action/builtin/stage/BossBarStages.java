package emaki.jiuwu.craft.corelib.api.action.builtin.stage;

import emaki.jiuwu.craft.corelib.api.action.builtin.stage.BossBarStore;

public final class BossBarStages {

    private BossBarStages() {
    }

    public static void clearAll() {
        BossBarStore.clear();
    }
}