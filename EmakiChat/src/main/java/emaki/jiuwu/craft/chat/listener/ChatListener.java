package emaki.jiuwu.craft.chat.listener;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import emaki.jiuwu.craft.chat.ChatService;
import emaki.jiuwu.craft.chat.state.PlayerChannelStateStore;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * 聊天接管：捕获聊天事件并改由频道路由投递，抑制原版广播。
 *
 * <p>T-08：{@code ChatInputService} 以 {@code LOWEST} 占用 AsyncChatEvent，本监听器在其后注册
 * 且 {@code ignoreCancelled=true}，尊重已被取消（输入捕获）的事件。回调内只做内存计算（T-06），
 * 落盘由 {@code ChatService} 异步处理。</p>
 */
public final class ChatListener implements Listener {

    private final ChatService chatService;
    private final PlayerChannelStateStore stateStore;

    public ChatListener(ChatService chatService, PlayerChannelStateStore stateStore) {
        this.chatService = chatService;
        this.stateStore = stateStore;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        stateStore.load(event.getPlayer().getUniqueId(), event.getPlayer().getName());
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        String message = PlainTextComponentSerializer.plainText().serialize(event.message());
        event.setCancelled(true);
        chatService.handleChat(player, message);
    }
}
