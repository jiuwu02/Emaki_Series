package emaki.jiuwu.craft.team.api.event;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.team.api.TeamSnapshot;

/**
 * Fired after any snapshot field of a team changes.
 *
 * <p>Consumers such as dungeon instances use this to refresh their view of a
 * team. The event carries the immutable post-change snapshot and its version.
 */
public class TeamSnapshotChangedEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final TeamSnapshot snapshot;

    public TeamSnapshotChangedEvent(TeamSnapshot snapshot) {
        this.snapshot = snapshot;
    }

    public TeamSnapshot snapshot() {
        return snapshot;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
