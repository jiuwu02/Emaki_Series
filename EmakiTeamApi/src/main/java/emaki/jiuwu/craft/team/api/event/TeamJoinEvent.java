package emaki.jiuwu.craft.team.api.event;

import java.util.UUID;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * Fired after a player joins a team and the change is persisted.
 */
public class TeamJoinEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID teamId;
    private final UUID playerId;
    private final int memberCount;

    public TeamJoinEvent(UUID teamId, UUID playerId, int memberCount) {
        this.teamId = teamId;
        this.playerId = playerId;
        this.memberCount = memberCount;
    }

    public UUID teamId() {
        return teamId;
    }

    public UUID playerId() {
        return playerId;
    }

    public int memberCount() {
        return memberCount;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
