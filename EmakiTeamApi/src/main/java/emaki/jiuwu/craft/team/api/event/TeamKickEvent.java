package emaki.jiuwu.craft.team.api.event;

import java.util.UUID;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * Fired after a member is kicked from a team and the change is persisted.
 */
public class TeamKickEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID teamId;
    private final UUID actorId;
    private final UUID targetId;
    private final int memberCount;

    public TeamKickEvent(UUID teamId, UUID actorId, UUID targetId, int memberCount) {
        this.teamId = teamId;
        this.actorId = actorId;
        this.targetId = targetId;
        this.memberCount = memberCount;
    }

    public UUID teamId() {
        return teamId;
    }

    public UUID actorId() {
        return actorId;
    }

    public UUID targetId() {
        return targetId;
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
