package emaki.jiuwu.craft.chat.notify;

import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;

public final class AlertService implements AutoCloseable {

    private record Alert(long seq, String text) {
    }

    private final MessageAccess messages;
    private final BlockingQueue<Alert> queue = new LinkedBlockingQueue<>();
    private final AtomicBoolean running = new AtomicBoolean(true);
    private Thread worker;

    public AlertService(MessageAccess messages) {
        this.messages = messages;
    }

    public void start() {
        if (worker != null) {
            return;
        }
        worker = new Thread(this::runLoop, "EmakiChat-AlertDispatch");
        worker.setDaemon(true);
        worker.start();
    }

    public void push(String text) {
        if (text == null || text.isBlank() || !running.get()) {
            return;
        }
        queue.offer(new Alert(System.nanoTime(), text));
    }

    public int pendingCount() {
        return queue.size();
    }

    private void runLoop() {
        while (running.get() || !queue.isEmpty()) {
            try {
                Alert alert = queue.poll(500, java.util.concurrent.TimeUnit.MILLISECONDS);
                if (alert == null) {
                    continue;
                }
                dispatch(alert.text());
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private void dispatch(String text) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.hasPermission("emakichat.mod.alert")) {
                messages.send(player, LogTag.CHAT, "alert.message", Map.of("detail", text));
            }
        }
    }

    @Override
    public void close() {
        running.set(false);
        if (worker != null) {
            worker.interrupt();
            try {
                worker.join(2000);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
            worker = null;
        }
    }
}
