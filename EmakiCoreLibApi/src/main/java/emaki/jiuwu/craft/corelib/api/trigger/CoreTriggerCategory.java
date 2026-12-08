package emaki.jiuwu.craft.corelib.api.trigger;

/**
 * Whether a built-in trigger is player-driven or passive
 *
 * <p>Only {@link #ACTIVE} triggers can have their original Bukkit event cancelled by a subscriber;
 * passive triggers observe moments that are already resolved</p>
 */
public enum CoreTriggerCategory {

    /** Player-driven triggers such as clicks and hotbar switches; their source event may be cancelled */
    ACTIVE,

    /** Passive triggers such as damage and death; they observe a moment that cannot be undone */
    PASSIVE
}
