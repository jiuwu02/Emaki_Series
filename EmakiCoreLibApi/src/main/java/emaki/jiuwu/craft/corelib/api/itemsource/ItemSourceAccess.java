package emaki.jiuwu.craft.corelib.api.itemsource;

import java.util.List;

import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

/** Public access contract for resolving, creating, and probing item sources. */
public interface ItemSourceAccess {

    ItemSourceRegistration registerProvider(@Nullable Plugin owner, @Nullable ItemSourceProvider provider);

    int revokeAll(@Nullable Plugin owner);

    @Nullable ItemSourceProvider providerOf(@Nullable ItemSourceKind kind);

    List<ItemSourceProvider> providers();

    @Nullable ItemSourceRef identifyItem(@Nullable ItemStack itemStack);

    @Nullable ItemStack createItem(@Nullable ItemSourceRef ref, int amount);

    boolean isAvailable(@Nullable ItemSourceRef ref);

    ItemSourceProbeResult probeShorthand(@Nullable String shorthand);

    ItemSourceProbeResult probe(@Nullable ItemSourceRef ref);

    String displayName(@Nullable ItemSourceRef ref);
}
