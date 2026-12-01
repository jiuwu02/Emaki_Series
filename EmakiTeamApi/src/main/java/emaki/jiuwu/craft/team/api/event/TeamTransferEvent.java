package emaki.jiuwu.craft.team.api.event;

import java.util.UUID;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * Fired after team leadership moves to another member.
 */
public class TeamTransferEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID teamId;
    private final UUID oldLeaderId;
    private final UUID newLeaderId;

    public TeamTransferEvent(UUID teamId, UUID oldLeaderId, UUID newLeaderId) {
        this.teamId = teamId;
        this.oldLeaderId = oldLeaderId;
        this.newLeaderId = newLeaderId;
    }

    public UUID teamId() {
        return teamId;
    }

    public UUID oldLeaderId() {
        return oldLeaderId;
    }

    public UUID newLeaderId() {
        return newLeaderId;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
