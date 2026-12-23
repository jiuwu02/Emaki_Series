package emaki.jiuwu.craft.corelib.api.execution;

import org.bukkit.Location;
import org.bukkit.entity.Entity;

/** Public contract for checking which thread owns a region of gameplay state. */
public interface ThreadOwnership {

    boolean isGlobalOwned();

    boolean isEntityOwned(Entity entity);

    boolean isLocationOwned(Location location);
}
