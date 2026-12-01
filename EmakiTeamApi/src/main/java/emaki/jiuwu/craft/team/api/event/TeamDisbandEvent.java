package emaki.jiuwu.craft.team.api.event;

import java.util.List;
import java.util.UUID;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * Fired after a team is disbanded and removed from storage.
 */
public class TeamDisbandEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID teamId;
    private final List<UUID> members;

    public TeamDisbandEvent(UUID teamId, List<UUID> members) {
        this.teamId = teamId;
        this.members = List.copyOf(members);
    }

    public UUID teamId() {
        return teamId;
    }

    public List<UUID> members() {
        return members;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
