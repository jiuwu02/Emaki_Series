package emaki.jiuwu.craft.team.listener;

import java.util.Map;
import java.util.UUID;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.team.api.TeamMemberView;
import emaki.jiuwu.craft.team.api.TeamSnapshot;
import emaki.jiuwu.craft.team.chat.TeamChatBackend;
import emaki.jiuwu.craft.team.service.RenameInputService;
import emaki.jiuwu.craft.team.service.TeamChatService;
import emaki.jiuwu.craft.team.service.TeamService;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

public final class TeamChatListener implements Listener {

    private final TeamService teams;
    private final TeamChatService chat;
    private final MessageAccess messages;
    private final DebugLoggerAccess debug;
    private final RenameInputService renameInputs;
    private final TeamChatBackend backend;

    public TeamChatListener(TeamService teams, TeamChatService chat, MessageAccess messages, DebugLoggerAccess debug,
            RenameInputService renameInputs, TeamChatBackend backend) {
        this.teams = teams;
        this.chat = chat;
        this.messages = messages;
        this.debug = debug;
        this.renameInputs = renameInputs;
        this.backend = backend;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        String plain = PlainTextComponentSerializer.plainText().serialize(event.message());
        if (renameInputs.handleChat(playerId, plain)) {
            event.setCancelled(true);
            return;
        }
        if (!chat.isToggled(playerId)) {
            return;
        }
        TeamSnapshot snapshot = teams.snapshotOf(playerId);
        if (snapshot.isEmpty()) {
            chat.remove(playerId);
            debug.log("team", playerId, "chat_suppressed", Map.of("player", player.getName(), "reason", "no_team"));
            return;
        }
        if (chat.coolingDown(playerId)) {
            debug.log("team", playerId, "chat_suppressed", Map.of("player", player.getName(), "reason", "cooldown"));
            messages.send(player, "chat.cooldown", Map.of());
            return;
        }
        event.setCancelled(true);
        chat.markCooldown(playerId);
        String text = plain;
        debug.log("team", playerId, "chat_channel", Map.of("player", player.getName(),
                "team", snapshot.name(), "length", String.valueOf(text.length())));
        if (backend != null && backend.available()
                && backend.send(player, snapshot.teamId(), snapshot.name(), text)) {
            return;
        }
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
