package emaki.jiuwu.craft.chat.notify;

import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.corelib.service.MessageService;

/**
 * 审核员告警 (FR-26): 高危命中推送, 告警不丢、顺序与发生顺序一致。
 *
 * <p>与处置通知 (即时遍历在线管理员, 可能乱序) 不同: 告警进入 FIFO 队列, 单消费者
 * 按序投递给持 {@code emakichat.mod.alert} 的在线审核员; 消费者退出前不丢弃,
 * 离线审核员自然收不到即时推送 (告警语义为在线推送, 事件本体另有审计留痕)。</p>
 */
public final class AlertService implements AutoCloseable {

    private record Alert(long seq, String text) {
    }

    private final MessageService messages;
    private final BlockingQueue<Alert> queue = new LinkedBlockingQueue<>();
    private final AtomicBoolean running = new AtomicBoolean(true);
    private Thread worker;

    public AlertService(MessageService messages) {
        this.messages = messages;
    }

    /** 启动按序投递线程。 */
    public void start() {
        if (worker != null) {
            return;
        }
        worker = new Thread(this::runLoop, "EmakiChat-AlertDispatch");
        worker.setDaemon(true);
        worker.start();
    }

    /**
     * 推送一条告警 (FIFO 保序, 调用线程只入队)。
     *
     * @param text 告警文本 (MiniMessage)
     */
    public void push(String text) {
        if (text == null || text.isBlank() || !running.get()) {
            return;
        }
        queue.offer(new Alert(System.nanoTime(), text));
    }

    /** 待投递告警数。 */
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
