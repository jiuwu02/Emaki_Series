package emaki.jiuwu.craft.chat.listener;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import emaki.jiuwu.craft.chat.ChatService;
import emaki.jiuwu.craft.chat.msg.MsgService;
import emaki.jiuwu.craft.chat.msg.PlayerMsgStateStore;
import emaki.jiuwu.craft.chat.state.PlayerChannelStateStore;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * 聊天接管：捕获聊天事件并改由频道路由投递，抑制原版广播；维护私聊在线快照与状态。
 *
 * <p>T-08：{@code ChatInputService} 以 {@code LOWEST} 占用 AsyncChatEvent，本监听器在其后注册
 * 且 {@code ignoreCancelled=true}，尊重已被取消（输入捕获）的事件。回调内只做内存计算（T-06），
 * 落盘由 {@code ChatService} 异步处理。join/quit 维护 {@link MsgService} 的线程安全在线快照
 * (供 CommandMapGuard 拦截器任意线程解析目标)。</p>
 */
public final class ChatListener implements Listener {

    private final ChatService chatService;
    private final PlayerChannelStateStore stateStore;
    private final MsgService msgService;
    private final PlayerMsgStateStore msgStateStore;

    public ChatListener(ChatService chatService, PlayerChannelStateStore stateStore,
            MsgService msgService, PlayerMsgStateStore msgStateStore) {
        this.chatService = chatService;
        this.stateStore = stateStore;
        this.msgService = msgService;
        this.msgStateStore = msgStateStore;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        stateStore.load(player.getUniqueId(), player.getName());
        msgStateStore.load(player.getUniqueId());
        msgService.track(player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        msgService.untrack(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        String message = PlainTextComponentSerializer.plainText().serialize(event.message());
        event.setCancelled(true);
        chatService.handleChat(player, message);
    }
}
