package emaki.jiuwu.craft.team.log;

import emaki.jiuwu.craft.corelib.api.log.LogTagType;

public enum TeamLogTag implements LogTagType {

    TEAM("team"),
    AUDIT("audit"),
    BONUS("bonus"),
    MIGRATE("migrate");

    private final String key;

    TeamLogTag(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }
}
