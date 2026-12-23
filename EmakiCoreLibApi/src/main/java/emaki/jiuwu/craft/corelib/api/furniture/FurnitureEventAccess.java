package emaki.jiuwu.craft.corelib.api.furniture;

import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

/** Public access contract for the normalized third-party furniture event relay. */
public interface FurnitureEventAccess {

    void subscribe(@Nullable Plugin subscriber, @Nullable FurnitureEventListener listener);

    void uninstall(@Nullable Plugin subscriber);
}
