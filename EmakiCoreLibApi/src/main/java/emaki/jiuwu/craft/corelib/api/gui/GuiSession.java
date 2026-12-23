package emaki.jiuwu.craft.corelib.api.gui;

import emaki.jiuwu.craft.corelib.api.gui.GuiItemBuilder;

import emaki.jiuwu.craft.corelib.api.gui.GuiTemplate;
import emaki.jiuwu.craft.corelib.api.gui.GuiSlot;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Collections;

import org.bukkit.Bukkit;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.expression.ExpressionEngine;
import emaki.jiuwu.craft.corelib.api.item.ConfiguredItemAccess;
import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import net.kyori.adventure.text.Component;

public final class GuiSession implements InventoryHolder {

    private final Plugin owner;
    private final Player viewer;
    private final GuiTemplate template;
    private final ConfiguredItemAccess configuredItemService;
    private final GuiRenderer renderer;
    private final GuiSessionHandler handler;
    private final GuiBackend backend;
    private final GuiSessionRegistry registry;
    private final Map<String, Object> replacements = new LinkedHashMap<>();
    private final Map<Integer, CachedSlot> renderedSlotCache = new LinkedHashMap<>();
    private final String plainTitle;
    private final Component titleComponent;
    private Inventory inventory;
    private long lastClickAt;
    private long renderRevision;

    public GuiSession(Plugin owner,
            Player viewer,
            GuiTemplate template,
            Map<String, ?> replacements,
            ConfiguredItemAccess configuredItemService,
            GuiRenderer renderer,
            GuiSessionHandler handler,
            GuiBackend backend,
            GuiSessionRegistry registry) {
        this.owner = owner;
        this.viewer = viewer;
        this.template = template;
        this.configuredItemService = configuredItemService;
        this.renderer = renderer;
        this.handler = handler == null ? new GuiSessionHandler() {
        } : handler;
        this.backend = backend == null ? new BukkitGuiBackend() : backend;
        this.registry = registry;
        if (replacements != null) {
            this.replacements.putAll(replacements);
        }
        this.titleComponent = MiniMessages.parse(resolveTitleString(template, this.replacements));
        this.plainTitle = MiniMessages.plain(this.titleComponent);
        this.inventory = createInventory(template, this.titleComponent);
    }

    public boolean tryConsumeClick(long intervalMs) {
        if (intervalMs <= 0L) {
            return true;
        }
        long now = System.currentTimeMillis();
        if (lastClickAt != 0L && now - lastClickAt < intervalMs) {
            return false;
        }
        lastClickAt = now;
        return true;
    }

    public void adoptInventory(Inventory existing) {
        this.inventory = existing;
    }

    private Inventory createInventory(GuiTemplate template, Component titleComponent) {
        InventoryType type = template.inventoryType();
        if (template.isChest()) {
            return Bukkit.createInventory(this, template.rows() * 9, titleComponent);
        }
        if (!isCreatable(type)) {
            return Bukkit.createInventory(this, Math.max(9, template.slotCount()), titleComponent);
        }
        return Bukkit.createInventory(this, type, titleComponent);
    }

    private static boolean isCreatable(InventoryType type) {
        if (type == null || type == InventoryType.CHEST) {
            return false;
        }
        return switch (type) {
            case CRAFTING, CREATIVE, PLAYER, MERCHANT -> false;
            default -> type.getDefaultSize() > 0;
        };
    }

    public static String resolveTitleString(GuiTemplate template, Map<String, ?> replacements) {
        if (template == null) {
            return "";
        }
        Map<String, ?> safeReplacements = replacements == null ? Map.of() : replacements;
        if (template.titleConfig() != null) {
            return ExpressionEngine.evaluateStringConfig(template.titleConfig(), safeReplacements);
        }
        return Texts.formatTemplate(template.title(), safeReplacements);
    }

    public void open() {
        backend.open(this, renderSlots());
    }

    public void refresh() {
        backend.applySlots(this, renderSlots());
    }

    public Map<Integer, ItemStack> renderSlots() {
        Map<Integer, ItemStack> renderedSlots = new LinkedHashMap<>();
        boolean cacheable = renderer == null;
        long revision = renderRevision;
        for (GuiSlot slot : template.slots().values()) {
            for (int index = 0; index < slot.slots().size(); index++) {
                int inventorySlot = slot.slots().get(index);
                GuiTemplate.ResolvedSlot resolved = new GuiTemplate.ResolvedSlot(slot, inventorySlot, index);
                ItemStack rendered = cacheable ? cachedSlot(inventorySlot, slot, revision) : null;
                if (rendered == null) {
                    rendered = renderer == null ? null : renderer.render(this, resolved);
                    if (rendered == null) {
                        rendered = GuiItemBuilder.build(slot.itemDefinition(), replacements, configuredItemService);
                    }
                    if (cacheable) {
                        renderedSlotCache.put(inventorySlot, new CachedSlot(revision, slot, rendered.clone()));
                    }
                }
                renderedSlots.put(inventorySlot, rendered);
            }
        }
        return renderedSlots;
    }

    private ItemStack cachedSlot(int inventorySlot, GuiSlot slot, long revision) {
        CachedSlot cached = renderedSlotCache.get(inventorySlot);
        if (cached == null || cached.revision != revision || cached.definition != slot) {
            return null;
        }
        return cached.item.clone();
    }

    public void applyRenderedSlots(Map<Integer, ItemStack> renderedSlots) {
        if (renderedSlots == null) {
            return;
        }
        int size = inventory.getSize();
        for (Integer slot : renderedSlots.keySet()) {
            if (slot == null || slot < 0 || slot >= size) {
                inventory.clear();
                for (Map.Entry<Integer, ItemStack> entry : renderedSlots.entrySet()) {
                    inventory.setItem(entry.getKey(), entry.getValue());
                }
                return;
            }
        }
        for (int slot = 0; slot < size; slot++) {
            ItemStack desired = renderedSlots.get(slot);
            ItemStack current = inventory.getItem(slot);
            if (java.util.Objects.equals(current, desired)) {
                continue;
            }
            inventory.setItem(slot, desired);
        }
    }

    public void replaceReplacements(Map<String, ?> values) {
        replacements.clear();
        if (values != null) {
            replacements.putAll(values);
        }
        renderRevision++;
    }

    public void putReplacement(String key, Object value) {
        if (key != null) {
            replacements.put(key, value);
            renderRevision++;
        }
    }

    public Plugin owner() {
        return owner;
    }

    public Player viewer() {
        return viewer;
    }

    public GuiTemplate template() {
        return template;
    }

    public GuiSessionHandler handler() {
        return handler;
    }

    public GuiBackend backend() {
        return backend;
    }

    public GuiSessionRegistry registry() {
        return registry;
    }

    public String title() {
        return plainTitle;
    }

    public String plainTitle() {
        return plainTitle;
    }

    public Component titleComponent() {
        return titleComponent;
    }

    public Map<String, Object> replacements() {
        return Collections.unmodifiableMap(replacements);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    private static final class CachedSlot {

        private final long revision;
        private final GuiSlot definition;
        private final ItemStack item;

        private CachedSlot(long revision, GuiSlot definition, ItemStack item) {
            this.revision = revision;
            this.definition = definition;
            this.item = item;
        }
    }
}
