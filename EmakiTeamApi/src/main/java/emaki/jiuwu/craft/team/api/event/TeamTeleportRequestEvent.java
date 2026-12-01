package emaki.jiuwu.craft.team.api.event;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.team.api.TeleportRequestView;

/**
 * Fired when a team teleport request is created, before confirmation.
 *
 * <p>Anti-cheat and region-protection plugins may cancel this event to veto
 * the request.
 */
public class TeamTeleportRequestEvent extends Event implements org.bukkit.event.Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final TeleportRequestView request;
    private boolean cancelled;

    public TeamTeleportRequestEvent(TeleportRequestView request) {
        this.request = request;
    }

    public TeleportRequestView request() {
        return request;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
