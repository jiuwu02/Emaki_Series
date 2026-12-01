package emaki.jiuwu.craft.team.listener;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import emaki.jiuwu.craft.team.service.TeamChatService;
import emaki.jiuwu.craft.team.service.TeamService;
import emaki.jiuwu.craft.team.service.TeleportService;

public final class ConnectionListener implements Listener {

    private final TeamService teams;
    private final TeleportService teleports;
    private final TeamChatService chat;

    public ConnectionListener(TeamService teams, TeleportService teleports, TeamChatService chat) {
        this.teams = teams;
        this.teleports = teleports;
        this.chat = chat;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        teleports.cancelWarmup(event.getPlayer().getUniqueId());
        chat.remove(event.getPlayer().getUniqueId());
        teams.handleQuit(event.getPlayer().getUniqueId());
    }
}
