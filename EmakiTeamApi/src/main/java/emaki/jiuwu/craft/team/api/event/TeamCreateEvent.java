package emaki.jiuwu.craft.team.api.event;

import java.util.UUID;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * Fired after a team is created and persisted.
 */
public class TeamCreateEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID teamId;
    private final UUID leaderId;

    public TeamCreateEvent(UUID teamId, UUID leaderId) {
        this.teamId = teamId;
        this.leaderId = leaderId;
    }

    public UUID teamId() {
        return teamId;
    }

    public UUID leaderId() {
        return leaderId;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
