package emaki.jiuwu.craft.team.domain;

public final class Limits {

    public static final int UNLIMITED = 0;
    public static final int ABSENT = -1;

    private Limits() {
    }

    public static int resolve(int globalLimit, int permissionLimit) {
        if (globalLimit == UNLIMITED) {
            return UNLIMITED;
        }
        if (permissionLimit == UNLIMITED) {
            return UNLIMITED;
        }
        if (permissionLimit == ABSENT) {
            return globalLimit;
        }
        return Math.max(globalLimit, permissionLimit);
    }

    public static boolean allows(int effectiveLimit, int currentSize) {
        return effectiveLimit == UNLIMITED || currentSize < effectiveLimit;
    }

    public static int permissionLimitOf(boolean[] hasLimitNode) {
        if (hasLimitNode[UNLIMITED]) {
            return UNLIMITED;
        }
        int best = ABSENT;
        for (int candidate = 1; candidate < hasLimitNode.length; candidate++) {
            if (hasLimitNode[candidate]) {
                best = best == ABSENT ? candidate : Math.max(best, candidate);
            }
        }
        return best;
    }
}
