package emaki.jiuwu.craft.skills.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.gui.GuiClickContext;
import emaki.jiuwu.craft.corelib.api.gui.GuiCloseContext;
import emaki.jiuwu.craft.corelib.api.gui.GuiDragContext;
import emaki.jiuwu.craft.corelib.api.gui.GuiSession;
import emaki.jiuwu.craft.corelib.api.gui.GuiSessionHandler;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplate;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerKind;
import emaki.jiuwu.craft.skills.EmakiSkillsPlugin;
import emaki.jiuwu.craft.skills.trigger.SkillTriggerView;
import emaki.jiuwu.craft.skills.service.PlayerSkillStateService;

public final class TriggerSelectGuiHandler implements GuiSessionHandler {

    static final String KEY_TARGET_SLOT = "target_slot";

    private final EmakiSkillsPlugin plugin;
    private final int targetSlot;
    private final PlayerSkillStateService stateService;
    private final SkillTriggerView triggerView;
    private final MessageAccess messageService;
    private final Runnable onBack;

    public TriggerSelectGuiHandler(EmakiSkillsPlugin plugin,
            int targetSlot,
            PlayerSkillStateService stateService,
            SkillTriggerView triggerView,
            MessageAccess messageService,
            Runnable onBack) {
        this.plugin = plugin;
        this.targetSlot = targetSlot;
        this.stateService = stateService;
        this.triggerView = triggerView;
        this.messageService = messageService;
        this.onBack = onBack;
    }

    @Override
    public void onSlotClick(GuiSession session, GuiClickContext click, GuiTemplate.ResolvedSlot slot) {
        click.setCancelled(true);
        if (slot == null || slot.definition() == null || slot.definition().type() == null) {
            return;
        }
        Player player = session.viewer();
        String type = slot.definition().type();

        switch (type) {
            case "trigger_option" -> handleTriggerOptionClick(session, slot, player);
            case "back" -> handleBack(player);
            default -> {  }
        }
    }

    @Override
    public void onPlayerInventoryClick(GuiSession session, GuiClickContext click) {
        if (click.isBlockedTransfer()) {
            click.setCancelled(true);
        }
    }

    @Override
    public void onDrag(GuiSession session, GuiDragContext drag) {
    }

    @Override
    public void onClose(GuiSession session, GuiCloseContext close) {
    }

    private void handleTriggerOptionClick(GuiSession session, GuiTemplate.ResolvedSlot slot, Player player) {
        List<CoreTriggerKind> enabledTriggers = getEnabledTriggers();
        int index = slot.slotIndex();
        if (index < 0 || index >= enabledTriggers.size()) {
            return;
        }

        CoreTriggerKind trigger = enabledTriggers.get(index);
        String triggerName = triggerView.displayName(trigger.id());

        String conflict = stateService.checkTriggerConflict(player, targetSlot, trigger.id());
        if (conflict != null) {
            messageService.send(player, "gui.trigger_conflict", Map.of(
                    "trigger", triggerName,
                    "reason", conflict
            ));
            return;
        }

        boolean success = stateService.bindTrigger(player, targetSlot, trigger.id());
        if (success) {
            messageService.send(player, "gui.trigger_bound", Map.of(
                    "trigger", triggerName,
                    "slot", targetSlot
            ));
        } else {
            messageService.send(player, "gui.trigger_bind_failed");
            return;
        }

        onBack.run();
    }

    private void handleBack(Player player) {
        onBack.run();
    }

    List<CoreTriggerKind> getEnabledTriggers() {
        return triggerView.enabledActiveKinds();
    }
}
