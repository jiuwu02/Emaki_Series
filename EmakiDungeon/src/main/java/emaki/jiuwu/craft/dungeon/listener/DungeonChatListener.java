package emaki.jiuwu.craft.dungeon.listener;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import io.papermc.paper.event.player.AsyncChatEvent;

import emaki.jiuwu.craft.dungeon.isolation.MessageIsolation;

public final class DungeonChatListener implements Listener {

    private final MessageIsolation isolation;

    public DungeonChatListener(MessageIsolation isolation) {
        this.isolation = isolation;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        isolation.applyChatViewers(event, event.getPlayer());
    }
}
