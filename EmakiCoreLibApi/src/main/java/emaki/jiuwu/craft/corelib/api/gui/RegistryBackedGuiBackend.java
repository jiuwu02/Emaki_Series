package emaki.jiuwu.craft.corelib.api.gui;
import emaki.jiuwu.craft.corelib.api.gui.GuiBackendRegistry;
import emaki.jiuwu.craft.corelib.api.gui.GuiSession;
import emaki.jiuwu.craft.corelib.api.gui.GuiBackend;

import java.util.Map;

import org.bukkit.inventory.ItemStack;

import emaki.jiuwu.craft.corelib.api.item.ConfiguredItemAccess;

public final class RegistryBackedGuiBackend implements GuiBackend {

    private final GuiBackendRegistry registry;
    private final ConfiguredItemAccess configuredItemService;

    public RegistryBackedGuiBackend(GuiBackendRegistry registry) {
        this(registry, null);
    }

    public RegistryBackedGuiBackend(GuiBackendRegistry registry, ConfiguredItemAccess configuredItemService) {
        this.registry = registry;
        this.configuredItemService = configuredItemService;
    }

    public GuiBackend resolveActive() {
        return registry.activeBackend();
    }

    @Override
    public void open(GuiSession session, Map<Integer, ItemStack> renderedSlots) {
        resolveActive().open(session, renderedSlots);
    }

    @Override
    public void applySlots(GuiSession session, Map<Integer, ItemStack> renderedSlots) {
        resolveActive().applySlots(session, renderedSlots);
    }

    @Override
    public void close(GuiSession session) {
        resolveActive().close(session);
    }

    @Override
    public String name() {
        return resolveActive().name();
    }

    @Override
    public ConfiguredItemAccess configuredItemService() {
        return configuredItemService;
    }

    @Override
    public void shutdown() {

    }
}
