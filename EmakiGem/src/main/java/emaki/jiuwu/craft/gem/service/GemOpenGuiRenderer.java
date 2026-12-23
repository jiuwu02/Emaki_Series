package emaki.jiuwu.craft.gem.service;

import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import emaki.jiuwu.craft.corelib.api.gui.GuiItemBuilder;
import emaki.jiuwu.craft.corelib.api.gui.GuiSlot;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplate;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.gem.EmakiGemPlugin;
import emaki.jiuwu.craft.gem.model.GemItemDefinition;
import emaki.jiuwu.craft.gem.model.GemState;
import emaki.jiuwu.craft.gem.model.SocketOpenerConfig;

final class GemOpenGuiRenderer {

    private static final String TEXT_PREFIX = "gui_text.open.";
    private static final String COMMON_PREFIX = "gui_text.common.";

    private final EmakiGemPlugin plugin;

    GemOpenGuiRenderer(EmakiGemPlugin plugin) {
        this.plugin = plugin;
    }

    public ItemStack renderSlot(GemOpenGuiSession state, GuiTemplate.ResolvedSlot resolvedSlot) {
        if (resolvedSlot == null || resolvedSlot.definition() == null) {
            return null;
        }
        GuiSlot slot = resolvedSlot.definition();
        String type = Texts.lower(slot.type());
        return switch (type) {
            case "target_item" -> renderTargetItem(state, slot);
            case "socket_info" -> renderSocketInfo(state, slot);
            case "opener_item" -> renderOpenerItem(state, slot);
            case "socket_slot" -> renderSocketSlot(state, resolvedSlot.slotIndex(), slot);
            case "preview_display" -> renderPreview(state, slot);
            case "confirm" -> renderConfirm(state, slot);
            default -> GuiItemBuilder.build(slot.itemDefinition(), Map.of(),
                    EmakiCoreLibApi.configuredItemService());
        };
    }

    public void refreshGui(GemOpenGuiSession state) {
        if (state == null || state.guiSession() == null) {
            return;
        }
        state.guiSession().refresh();
    }

    private ItemStack renderTargetItem(GemOpenGuiSession state, GuiSlot guiSlot) {
        ItemStack targetItem = state.targetItem();
        if (targetItem == null) {
            String title = text("target_empty_name", "<aqua>放入装备</aqua>");
            List<String> lore = List.of(
                    text("target_empty_lore_1", "<gray>将需要开孔的装备放入此槽</gray>"),
                    common("click_take_back", "<gray>支持从光标放入, 也可点击取回</gray>")
            );
            return buildConfiguredItem(guiSlot, Material.LIGHT_BLUE_STAINED_GLASS_PANE, title, lore,
                    linesReplacements("target_title", title, "target_lines", lore));
        }
        return targetItem.clone();
    }

    private Map<String, Object> linesReplacements(String titleKey, String title, String linesKey, List<String> lines) {
        Map<String, Object> replacements = new LinkedHashMap<>();
        replacements.put(titleKey, title);
        replacements.put(linesKey, lines);
        return replacements;
    }

    private ItemStack renderSocketInfo(GemOpenGuiSession state, GuiSlot guiSlot) {
        ItemStack targetItem = state.targetItem();
        GemItemDefinition itemDefinition = plugin.stateService().resolveItemDefinition(targetItem);
        GemState gemState = itemDefinition == null ? null : plugin.stateService().resolveState(targetItem, itemDefinition);
        String title = text("info_name", "<gold>开孔信息</gold>");
        List<String> lore = new ArrayList<>();
        if (itemDefinition == null || gemState == null) {
            lore.add(text("no_target_line_1", "<red>尚未放入有效装备</red>"));
            lore.add(text("no_target_line_2", "<gray>请先放入可开孔装备</gray>"));
            return buildConfiguredItem(guiSlot, Material.BOOK, title, lore, infoReplacements(title, lore));
        }
        int total = itemDefinition.slots().size();
        int opened = gemState.openedSlotIndexes().size();
        int locked = Math.max(0, total - opened);
        lore.add(text("equipment_definition", Map.of("item", itemDefinition.id()), "<gray>装备定义: <gold>%item%</gold></gray>"));
        lore.add(text("opened_count", Map.of("opened", opened, "total", total), "<gray>已开孔: <green>%opened%</green>/<yellow>%total%</yellow></gray>"));
        lore.add(text("locked_count", Map.of("locked", locked), "<gray>未开孔: <yellow>%locked%</yellow></gray>"));
        lore.add(text("info_hint", "<gray>先放入开孔器, 再点击下方锁定槽位</gray>"));
        Map<String, Object> replacements = infoReplacements(title, lore);
        replacements.put("item", itemDefinition.id());
        replacements.put("opened", opened);
        replacements.put("total", total);
        replacements.put("locked", locked);
        return buildConfiguredItem(guiSlot, Material.BOOK, title, lore, replacements);
    }

    private Map<String, Object> infoReplacements(String title, List<String> lines) {
        Map<String, Object> replacements = new LinkedHashMap<>();
        replacements.put("info_title", title);
        replacements.put("info_lines", lines);
        replacements.put("item", common("none", "无"));
        replacements.put("opened", 0);
        replacements.put("total", 0);
        replacements.put("locked", 0);
        return replacements;
    }

    private ItemStack renderOpenerItem(GemOpenGuiSession state, GuiSlot guiSlot) {
        ItemStack openerItem = state.openerItem();
        if (openerItem == null) {
            String title = text("opener_empty_name", "<light_purple>放入开孔器</light_purple>");
            List<String> lore = List.of(
                    text("opener_empty_lore_1", "<gray>将开孔器放入此槽</gray>"),
                    common("click_take_back", "<gray>支持从光标放入, 也可点击取回</gray>")
            );
            return buildConfiguredItem(guiSlot, Material.AMETHYST_SHARD, title, lore,
                    linesReplacements("opener_title", title, "opener_lines", lore));
        }
        return openerItem.clone();
    }

    private ItemStack renderSocketSlot(GemOpenGuiSession state, int displayIndex, GuiSlot guiSlot) {
        ItemStack targetItem = state.targetItem();
        GemItemDefinition itemDefinition = plugin.stateService().resolveItemDefinition(targetItem);
        GemState gemState = itemDefinition == null ? null : plugin.stateService().resolveState(targetItem, itemDefinition);
        if (itemDefinition != null && displayIndex >= itemDefinition.slots().size()) {
            return hiddenSlot();
        }
        if (itemDefinition == null || gemState == null) {
            String unusedTitle = text("unused_slot_name", "<dark_gray>未使用插槽</dark_gray>");
            List<String> unusedLore = List.of(
                    text("unused_slot_lore", "<dark_gray>当前装备没有这个槽位</dark_gray>")
            );
            return buildConfiguredItem(guiSlot, Material.BLACK_STAINED_GLASS_PANE, unusedTitle, unusedLore,
                    slotReplacements(unusedTitle, unusedLore));
        }
        GemItemDefinition.SocketSlot slot = itemDefinition.slots().get(displayIndex);
        int slotIndex = slot.index();
        boolean selected = state.selectedSlotIndex() == slotIndex;
        boolean hasOpenerItem = plugin.itemMatcher().isOpenerItem(state.mutableOpenerItem());
        SocketOpenerConfig opener = plugin.itemMatcher().matchOpenerForType(state.mutableOpenerItem(), slot.type());
        if (gemState.isOpened(slotIndex)) {
            String openedState = text("socket_opened", "已开孔");
            String openedTitle = slotTitle(slot, slotIndex, openedState);
            List<String> openedLore = List.of(
                    text("already_opened_1", "<gray>该槽位已经开启</gray>"),
                    text("already_opened_2", "<dark_gray>请在未开孔槽位上执行开孔</dark_gray>")
            );
            Map<String, Object> openedReplacements = slotReplacements(openedTitle, openedLore);
            openedReplacements.put("slot", slotIndex);
            openedReplacements.put("type", slot.displayName());
            openedReplacements.put("state", openedState);
            return buildConfiguredItem(guiSlot, baseSocketMaterial(slot.type()), openedTitle, openedLore,
                    openedReplacements);
        }
        List<String> lore = new ArrayList<>();
        lore.add(socketType(slot.displayName()));
        lore.add(text("not_opened", "<red>当前尚未开孔</red>"));
        if (!hasOpenerItem) {
            lore.add(text("place_opener", "<gray>请先放入开孔器</gray>"));
        } else if (opener == null) {
            lore.add(text("opener_incompatible", "<red>当前开孔器无法开启此类型槽位</red>"));
        } else {
            lore.add(text("click_select", "<gray>点击可选择该槽位进行开孔</gray>"));
        }
        if (selected) {
            lore.add(text("selected", "<green>已选择该槽位</green>"));
        }
        String lockedState = text("socket_locked", "锁定");
        String lockedTitle = slotTitle(slot, slotIndex, lockedState);
        Map<String, Object> replacements = slotReplacements(lockedTitle, lore);
        replacements.put("slot", slotIndex);
        replacements.put("type", slot.displayName());
        replacements.put("state", lockedState);
        return buildConfiguredItem(guiSlot, Material.GRAY_STAINED_GLASS_PANE, lockedTitle, lore, replacements);
    }

    private Map<String, Object> slotReplacements(String title, List<String> lines) {
        Map<String, Object> replacements = new LinkedHashMap<>();
        replacements.put("slot_title", title);
        replacements.put("slot_lines", lines);
        replacements.put("slot", 0);
        replacements.put("type", common("none", "无"));
        replacements.put("state", common("none", "无"));
        return replacements;
    }

    private ItemStack renderPreview(GemOpenGuiSession state, GuiSlot guiSlot) {
        String title = text("preview_name", "<gold>开孔预览</gold>");
        List<String> lore = new ArrayList<>();
        if (state.mutableTargetItem() == null) {
            lore.add(text("preview_empty", "<gray>这里会显示待开孔装备与目标槽位预览</gray>"));
            return buildConfiguredItem(guiSlot, Material.WRITABLE_BOOK, title, lore,
                    previewReplacements(title, lore));
        }
        GemItemDefinition itemDefinition = plugin.stateService().resolveItemDefinition(state.mutableTargetItem());
        GemItemDefinition.SocketSlot slot = itemDefinition == null ? null : itemDefinition.slot(state.selectedSlotIndex());
        String equipment = itemDefinition == null ? common("unrecognized", "未识别") : itemDefinition.id();
        lore.add(text("preview_equipment", Map.of("item", equipment), "<gray>装备: <yellow>%item%</yellow></gray>"));
        SocketOpenerConfig opener = slot == null
                ? plugin.itemMatcher().matchOpenerItem(state.mutableOpenerItem())
                : plugin.itemMatcher().matchOpenerForType(state.mutableOpenerItem(), slot.type());
        String openerLabel = openerText(state, opener);
        String slotLabel = slot == null
                ? text("slot_not_selected", "未选择")
                : "#" + slot.index() + " " + slot.displayName();
        lore.add(text("preview_opener", Map.of("opener", openerLabel), "<gray>开孔器: <yellow>%opener%</yellow></gray>"));
        lore.add(text("preview_slot", Map.of("slot", slotLabel), "<gray>目标槽位: <yellow>%slot%</yellow></gray>"));
        lore.add(text("preview_hint", "<gray>确认后会为该锁定槽位执行一次开孔</gray>"));
        Map<String, Object> replacements = previewReplacements(title, lore);
        replacements.put("item", equipment);
        replacements.put("opener", openerLabel);
        replacements.put("slot", slotLabel);
        return buildConfiguredItem(guiSlot, Material.WRITABLE_BOOK, title, lore, replacements);
    }

    private Map<String, Object> previewReplacements(String title, List<String> lines) {
        Map<String, Object> replacements = new LinkedHashMap<>();
        replacements.put("preview_title", title);
        replacements.put("preview_lines", lines);
        replacements.put("item", common("none", "无"));
        replacements.put("opener", common("none", "无"));
        replacements.put("slot", common("none", "无"));
        return replacements;
    }

    private ItemStack renderConfirm(GemOpenGuiSession state, GuiSlot guiSlot) {
        if (state.mutableTargetItem() == null || state.mutableOpenerItem() == null || state.selectedSlotIndex() < 0) {
            String inactiveTitle = text("confirm_name_inactive", "<gray>确认开孔</gray>");
            List<String> inactiveLore = List.of(
                    text("confirm_inactive_lore", "<dark_gray>请先放入装备, 开孔器, 并选择一个锁定槽位</dark_gray>")
            );
            return buildConfiguredItem(guiSlot, Material.GRAY_STAINED_GLASS_PANE, inactiveTitle, inactiveLore,
                    linesReplacements("confirm_title", inactiveTitle, "confirm_lines", inactiveLore));
        }
        String title = text("confirm_name_active", "<green>确认开孔</green>");
        List<String> lore = List.of(
                text("confirm_active_lore", "<gray>点击执行当前预览中的开孔操作</gray>")
        );
        return buildConfiguredItem(guiSlot, Material.LIME_STAINED_GLASS_PANE, title, lore,
                linesReplacements("confirm_title", title, "confirm_lines", lore));
    }

    private ItemStack buildConfiguredItem(GuiSlot slot,
            Material material,
            String name,
            List<String> lore,
            Map<String, ?> replacements) {
        String item = Texts.isBlank(slot == null ? null : slot.item()) ? material.name() : slot.item();
        return GuiItemBuilder.build(
                GemGuiTemplates.configuredDefinition(slot, item, name, lore),
                replacements,
                EmakiCoreLibApi.configuredItemService()
        );
    }

    private Material baseSocketMaterial(String type) {
        return switch (Texts.lower(type)) {
            case "attack" -> Material.RED_STAINED_GLASS_PANE;
            case "defense" -> Material.BLUE_STAINED_GLASS_PANE;
            case "utility" -> Material.GREEN_STAINED_GLASS_PANE;
            default -> Material.WHITE_STAINED_GLASS_PANE;
        };
    }

    private ItemStack hiddenSlot() {
        return new ItemStack(Material.AIR);
    }

    private String slotTitle(GemItemDefinition.SocketSlot slot, int slotIndex, String stateText) {
        return common("slot_title", Map.of("name", slot.displayName(), "slot", slotIndex, "state", stateText), "<white>%name% <gray>(#%slot% %state%)</gray></white>");
    }

    private String socketType(String displayName) {
        return common("socket_type", Map.of("type", displayName), "<gray>槽位类型: <yellow>%type%</yellow></gray>");
    }

    private String openerText(GemOpenGuiSession state, SocketOpenerConfig opener) {
        if (state.mutableOpenerItem() == null) {
            return text("opener_not_placed", "未放入");
        }
        return opener == null ? text("opener_placed_pending", "已放入, 待选择槽位") : opener.id();
    }

    private String text(String key, String fallback) {
        return text(key, Map.of(), fallback);
    }

    private String text(String key, Map<String, ?> placeholders, String fallback) {
        return resolve(TEXT_PREFIX + key, placeholders, fallback);
    }

    private String common(String key, String fallback) {
        return common(key, Map.of(), fallback);
    }

    private String common(String key, Map<String, ?> placeholders, String fallback) {
        return resolve(COMMON_PREFIX + key, placeholders, fallback);
    }

    private String resolve(String key, Map<String, ?> placeholders, String fallback) {
        String value = plugin.messageService().message(key, placeholders);
        return Texts.isBlank(value) || key.equals(value) ? fallback : value;
    }
}
