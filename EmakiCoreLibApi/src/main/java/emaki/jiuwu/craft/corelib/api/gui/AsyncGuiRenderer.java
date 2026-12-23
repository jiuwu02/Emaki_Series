package emaki.jiuwu.craft.corelib.api.gui;
import emaki.jiuwu.craft.corelib.api.gui.GuiSession;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.bukkit.inventory.ItemStack;

import emaki.jiuwu.craft.corelib.api.async.AsyncTaskScheduler;
import emaki.jiuwu.craft.corelib.api.monitor.PerformanceMonitor;

public final class AsyncGuiRenderer {

    private final AsyncTaskScheduler scheduler;
    private final PerformanceMonitor performanceMonitor;

    public AsyncGuiRenderer(AsyncTaskScheduler scheduler, PerformanceMonitor performanceMonitor) {
        this.scheduler = scheduler;
        this.performanceMonitor = performanceMonitor;
    }

    CompletableFuture<Map<Integer, ItemStack>> prepare(GuiSession session) {
        if (session == null) {
            return CompletableFuture.completedFuture(Map.of());
        }
        String renderKey = "gui-render:" + session.template().id();
        if (scheduler == null) {
            return CompletableFuture.completedFuture(render(session, renderKey));
        }
        return scheduler.supplyAsync(
                renderKey,
                AsyncTaskScheduler.TaskPriority.NORMAL,
                5_000L,
                () -> render(session, renderKey)
        );
    }

    private Map<Integer, ItemStack> render(GuiSession session, String renderKey) {
        if (performanceMonitor == null) {
            return session.renderSlots();
        }
        return performanceMonitor.measure(renderKey, session::renderSlots);
    }
}
