package emaki.jiuwu.craft.corelib.api.gui;

import emaki.jiuwu.craft.corelib.api.gui.GuiDragContext;

import emaki.jiuwu.craft.corelib.api.gui.GuiClickContext;
import emaki.jiuwu.craft.corelib.api.gui.GuiCloseContext;

import emaki.jiuwu.craft.corelib.api.gui.GuiTemplate;

public interface GuiSessionHandler {

    default void onSlotClick(GuiSession session, GuiClickContext click, GuiTemplate.ResolvedSlot slot) {
    }

    default void onPlayerInventoryClick(GuiSession session, GuiClickContext click) {
    }

    default void onDrag(GuiSession session, GuiDragContext drag) {
    }

    default void onClose(GuiSession session, GuiCloseContext close) {
    }
}
