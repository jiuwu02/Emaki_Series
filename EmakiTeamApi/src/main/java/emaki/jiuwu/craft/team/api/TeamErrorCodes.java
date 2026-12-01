package emaki.jiuwu.craft.team.api;

/**
 * Stable string error codes carried by {@link Result#code()}.
 *
 * <p>Every failure returned by a facade call names one of these identifiers;
 * the paired {@code messageKey} of the same {@link Result} selects the
 * language entry used to render it. The set only grows within a major version;
 * semantics of an existing code never change without a major bump.
 */
public final class TeamErrorCodes {

    /** The player does not belong to any team. */
    public static final String NOT_IN_TEAM = "NOT_IN_TEAM";
    /** The player already belongs to a team. */
    public static final String ALREADY_IN_TEAM = "ALREADY_IN_TEAM";
    /** No team exists for the given name or id. */
    public static final String TEAM_NOT_FOUND = "TEAM_NOT_FOUND";
    /** The team has reached its member limit. */
    public static final String TEAM_FULL = "TEAM_FULL";
    /** The team name violates the configured character or length rules. */
    public static final String TEAM_NAME_INVALID = "TEAM_NAME_INVALID";
    /** The team name is shorter or longer than the configured bounds. */
    public static final String TEAM_NAME_LENGTH = "TEAM_NAME_LENGTH";
    /** Another team already uses the requested name. */
    public static final String TEAM_NAME_TAKEN = "TEAM_NAME_TAKEN";
    /** The create cooldown has not elapsed for this player. */
    public static final String TEAM_CREATE_COOLDOWN = "TEAM_CREATE_COOLDOWN";
    /** The configured create fee could not be paid. */
    public static final String INSUFFICIENT_FUNDS = "INSUFFICIENT_FUNDS";
    /** The configured create condition is not satisfied. */
    public static final String CREATE_CONDITION_UNMET = "CREATE_CONDITION_UNMET";
    /** The caller lacks the command permission for this action. */
    public static final String NO_PERMISSION = "NO_PERMISSION";
    /** The caller's team role does not allow this action. */
    public static final String ROLE_DENIED = "ROLE_DENIED";
    /** The acting player is not the team leader. */
    public static final String NOT_LEADER = "NOT_LEADER";
    /** The referenced player is not online. */
    public static final String TARGET_OFFLINE = "TARGET_OFFLINE";
    /** The referenced player does not exist. */
    public static final String TARGET_NOT_FOUND = "TARGET_NOT_FOUND";
    /** The target player is not a member of the caller's team. */
    public static final String TARGET_NOT_TEAMMATE = "TARGET_NOT_TEAMMATE";
    /** The target player already belongs to a team. */
    public static final String TARGET_IN_TEAM = "TARGET_IN_TEAM";
    /** The target player is the caller. */
    public static final String TARGET_IS_SELF = "TARGET_IS_SELF";
    /** A pending invite or apply already exists for the target player. */
    public static final String INVITE_PENDING = "INVITE_PENDING";
    /** No pending invite matches the request. */
    public static final String INVITE_NOT_FOUND = "INVITE_NOT_FOUND";
    /** The invite has passed its configured validity window. */
    public static final String INVITE_EXPIRED = "INVITE_EXPIRED";
    /** The team's join mode forbids this join or apply. */
    public static final String MODE_FORBIDDEN = "MODE_FORBIDDEN";
    /** The player has too many pending applies. */
    public static final String APPLY_LIMIT = "APPLY_LIMIT";
    /** The team changed concurrently; the caller should retry. */
    public static final String TEAM_BUSY = "TEAM_BUSY";
    /** The expected version did not match the stored version. */
    public static final String STALE_SNAPSHOT = "STALE_SNAPSHOT";
    /** Teleportation is disabled by the master switch. */
    public static final String TELEPORT_DISABLED = "TELEPORT_DISABLED";
    /** The teleport cooldown has not elapsed. */
    public static final String TELEPORT_COOLDOWN = "TELEPORT_COOLDOWN";
    /** Cross-world teleportation is disabled. */
    public static final String CROSS_WORLD_DISABLED = "CROSS_WORLD_DISABLED";
    /** The source or target world is on the teleport block list. */
    public static final String WORLD_BLOCKED = "WORLD_BLOCKED";
    /** The warmup was interrupted because the player moved. */
    public static final String WARMUP_CANCELLED = "WARMUP_CANCELLED";
    /** The team has no other online member to invite. */
    public static final String NO_OTHER_ONLINE_MEMBER = "NO_OTHER_ONLINE_MEMBER";
    /** No teleport request matches the given id. */
    public static final String REQUEST_NOT_FOUND = "REQUEST_NOT_FOUND";
    /** The teleport request already finished. */
    public static final String REQUEST_FINISHED = "REQUEST_FINISHED";
    /** A protection listener vetoed the teleport request. */
    public static final String REQUEST_DECLINED = "REQUEST_DECLINED";
    /** The command requires an in-game player sender. */
    public static final String PLAYER_ONLY = "PLAYER_ONLY";
    /** A dangerous action requires an explicit confirmation argument. */
    public static final String CONFIRM_REQUIRED = "CONFIRM_REQUIRED";
    /** The requested role id is not defined in the configuration. */
    public static final String ROLE_NOT_FOUND = "ROLE_NOT_FOUND";
    /** The display name violates the configured character or length rules. */
    public static final String DISPLAY_NAME_INVALID = "DISPLAY_NAME_INVALID";
    /** Migration is disabled by configuration. */
    public static final String MIGRATE_DISABLED = "MIGRATE_DISABLED";
    /** The migration source data does not exist. */
    public static final String MIGRATE_SOURCE_MISSING = "MIGRATE_SOURCE_MISSING";
    /** The migration source data version does not match. */
    public static final String MIGRATE_VERSION_MISMATCH = "MIGRATE_VERSION_MISMATCH";
    /** The source team was already migrated before. */
    public static final String ALREADY_MIGRATED = "ALREADY_MIGRATED";
    /** The contribution amount is zero or otherwise not applicable. */
    public static final String INVALID_AMOUNT = "INVALID_AMOUNT";
    /** This server holds no cross-server write lease for the acting player. */
    public static final String LEASE_UNAVAILABLE = "LEASE_UNAVAILABLE";

    private TeamErrorCodes() {
    }
}
