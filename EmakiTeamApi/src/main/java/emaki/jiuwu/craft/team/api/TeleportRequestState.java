package emaki.jiuwu.craft.team.api;

/**
 * Lifecycle state of a teleport request.
 *
 * <p>Transitions are one-way only: {@link #PENDING} may move to
 * {@link #CONFIRMED}, {@link #REJECTED}, {@link #CANCELLED} or {@link #EXPIRED},
 * and {@link #CONFIRMED} may only move to {@link #EXECUTED}.
 */
public enum TeleportRequestState {

    /** Waiting for the receiver to confirm. */
    PENDING,
    /** Confirmed and waiting for warmup completion. */
    CONFIRMED,
    /** The teleport was executed. */
    EXECUTED,
    /** The receiver rejected the request. */
    REJECTED,
    /** The receiver cancelled the request. */
    CANCELLED,
    /** The validity window elapsed. */
    EXPIRED
}
