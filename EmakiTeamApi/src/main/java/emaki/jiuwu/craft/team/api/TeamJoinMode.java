package emaki.jiuwu.craft.team.api;

import java.util.Locale;

/**
 * Join policy chosen per team by its leader.
 */
public enum TeamJoinMode {

    /** Any player may join directly with the join command. */
    OPEN("open"),
    /** Players submit an application that the leader approves. */
    APPLY("apply"),
    /** Only invited players may join. */
    INVITE_ONLY("invite_only");

    private final String id;

    TeamJoinMode(String id) {
        this.id = id;
    }

    /**
     * {@return the stable configuration identifier of this mode}
     */
    public String id() {
        return id;
    }

    /**
     * Resolves a configuration identifier to a mode.
     *
     * @param id configuration identifier, matched case-insensitively
     * @return the matching mode, or {@code null} when the identifier is unknown
     */
    public static TeamJoinMode fromId(String id) {
        if (id == null) {
            return null;
        }
        String normalized = id.trim().toLowerCase(Locale.ROOT);
        for (TeamJoinMode mode : values()) {
            if (mode.id.equals(normalized)) {
                return mode;
            }
        }
        return null;
    }
}
