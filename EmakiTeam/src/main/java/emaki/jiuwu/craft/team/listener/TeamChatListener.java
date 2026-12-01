package emaki.jiuwu.craft.team.listener;

import java.util.Map;
import java.util.UUID;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.team.api.TeamMemberView;
import emaki.jiuwu.craft.team.service.TeamChatService;
import emaki.jiuwu.craft.team.service.TeamService;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

public final class TeamChatListener implements Listener {

    private final TeamService teams;
    private final TeamChatService chat;
    private final MessageService messages;

    public TeamChatListener(TeamService teams, TeamChatService chat, MessageService messages) {
        this.teams = teams;
        this.chat = chat;
        this.messages = messages;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        if (!chat.isToggled(playerId)) {
            return;
        }
        if (teams.snapshotOf(playerId).isEmpty()) {
            chat.remove(playerId);
            return;
        }
        if (chat.coolingDown(playerId)) {
            messages.send(player, "chat.cooldown", Map.of());
            return;
        }
        event.setCancelled(true);
        chat.markCooldown(playerId);
        String text = PlainTextComponentSerializer.plainText().serialize(event.message());
        Map<String, Object> args = Map.of("player", player.getName(), "message", text);
        for (TeamMemberView member : teams.snapshotOf(playerId).members()) {
            if (member.online()) {
                Player target = org.bukkit.Bukkit.getPlayer(member.playerId());
                if (target != null) {
                    messages.send(target, "chat.format", args);
                }
            }
        }
    }
}
