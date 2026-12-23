package emaki.jiuwu.craft.corelib.api.item;

import java.util.Map;

import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Public access contract for creating and applying configured items. */
public interface ConfiguredItemAccess {

    ItemBuildResult create(@Nullable ConfiguredItemDefinition definition, @Nullable Map<String, ?> replacements);

    ItemBuildResult apply(@Nullable ItemStack baseItem, @Nullable ConfiguredItemDefinition definition,
            @Nullable Map<String, ?> replacements);

    java.util.List<emaki.jiuwu.craft.corelib.api.item.ItemComponentCapability> capabilities();
}
