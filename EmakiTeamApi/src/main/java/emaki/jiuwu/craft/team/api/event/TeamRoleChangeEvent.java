package emaki.jiuwu.craft.team.api.event;

import java.util.UUID;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * Fired after a member's team role is reassigned.
 */
public class TeamRoleChangeEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID teamId;
    private final UUID playerId;
    private final String oldRoleId;
    private final String newRoleId;

    public TeamRoleChangeEvent(UUID teamId, UUID playerId, String oldRoleId, String newRoleId) {
        this.teamId = teamId;
        this.playerId = playerId;
        this.oldRoleId = oldRoleId;
        this.newRoleId = newRoleId;
    }

    public UUID teamId() {
        return teamId;
    }

    public UUID playerId() {
        return playerId;
    }

    public String oldRoleId() {
        return oldRoleId;
    }

    public String newRoleId() {
        return newRoleId;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
