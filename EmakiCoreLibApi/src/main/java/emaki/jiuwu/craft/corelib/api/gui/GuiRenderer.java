package emaki.jiuwu.craft.corelib.api.gui;

import emaki.jiuwu.craft.corelib.api.gui.GuiTemplate;

import org.bukkit.inventory.ItemStack;

@FunctionalInterface
public interface GuiRenderer {

    ItemStack render(GuiSession session, GuiTemplate.ResolvedSlot slot);
}
