package emaki.jiuwu.craft.team.api.event;

import java.util.UUID;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * Fired after one dungeon party was migrated into an EmakiTeam team.
 */
public class TeamMigrateEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID teamId;
    private final String sourceRef;
    private final boolean dryRun;

    public TeamMigrateEvent(UUID teamId, String sourceRef, boolean dryRun) {
        this.teamId = teamId;
        this.sourceRef = sourceRef;
        this.dryRun = dryRun;
    }

    public UUID teamId() {
        return teamId;
    }

    public String sourceRef() {
        return sourceRef;
    }

    public boolean dryRun() {
        return dryRun;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
