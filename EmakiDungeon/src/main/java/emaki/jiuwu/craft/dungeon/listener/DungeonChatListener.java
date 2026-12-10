package emaki.jiuwu.craft.dungeon.listener;

import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import io.papermc.paper.event.player.AsyncChatEvent;

import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.dungeon.chat.ChatBackend;
import emaki.jiuwu.craft.dungeon.isolation.MessageIsolation;
import emaki.jiuwu.craft.dungeon.party.PartyView;
import emaki.jiuwu.craft.dungeon.team.TeamAccess;

public final class DungeonChatListener implements Listener {

    private final MessageIsolation isolation;
    private final String format;
    private final ChatBackend chatBackend;
    private final String sessionId;

    public DungeonChatListener(MessageIsolation isolation, String format, ChatBackend chatBackend, String sessionId) {
        this.isolation = isolation;
        this.format = format;
        this.chatBackend = chatBackend;
        this.sessionId = sessionId == null ? "" : sessionId;
    }

    private String sessionIdOf(PartyView party) {
        String prefix = sessionId == null || sessionId.isBlank() ? "dungeon" : sessionId;
        return party == null || party.teamId() == null ? prefix : prefix + "_" + party.teamId();
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (TeamAccess.inChatChannel(player.getUniqueId())) {
            PartyView party = TeamAccess.of(player.getUniqueId());
            if (!party.isEmpty()) {
                event.setCancelled(true);
                String plain = MiniMessages.plainText(event.message());
                if (chatBackend != null && chatBackend.available()
                        && chatBackend.sendToSession(player, sessionIdOf(party), plain)) {
                    return;
                }
                String rendered = Texts.formatTemplate(format, Map.of(
                        "player", player.getName(),
                        "message", plain
                ));
                var component = MiniMessages.parse(rendered);
                for (UUID memberId : TeamAccess.memberIds(party)) {
                    Player member = Bukkit.getPlayer(memberId);
                    if (member != null) {
                        member.sendMessage(component);
                    }
                }
                return;
            }
        }
        isolation.applyChatViewers(event, player);
    }
}
