package emaki.jiuwu.craft.corelib.api.gui;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

import org.bukkit.inventory.ItemStack;

import emaki.jiuwu.craft.corelib.api.item.ConfiguredItemAccess;

public interface GuiBackend {

    void open(GuiSession session, Map<Integer, ItemStack> renderedSlots);

    void applySlots(GuiSession session, Map<Integer, ItemStack> renderedSlots);

    void close(GuiSession session);

    String name();

    default boolean supportsInPlaceSwitch() {
        return false;
    }

    default ConfiguredItemAccess configuredItemService() {
        return null;
    }

    default boolean shutdownRequiresOwnerThread() {
        return true;
    }

    default CompletionStage<Void> shutdownAsync() {
        try {
            shutdown();
            return CompletableFuture.completedFuture(null);
        } catch (Throwable throwable) {
            return CompletableFuture.failedFuture(throwable);
        }
    }

    default void shutdown() {
    }
}
