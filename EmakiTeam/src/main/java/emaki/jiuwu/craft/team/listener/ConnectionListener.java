package emaki.jiuwu.craft.team.listener;

import java.util.Map;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.team.service.TeamChatService;
import emaki.jiuwu.craft.team.service.TeamService;
import emaki.jiuwu.craft.team.service.TeleportService;
import emaki.jiuwu.craft.team.service.WriteLeaseGate;

public final class ConnectionListener implements Listener {

    private final TeamService teams;
    private final TeleportService teleports;
    private final TeamChatService chat;
    private final WriteLeaseGate gate;
    private final MessageAccess messages;

    public ConnectionListener(TeamService teams, TeleportService teleports, TeamChatService chat,
            WriteLeaseGate gate, MessageAccess messages) {
        this.teams = teams;
        this.teleports = teleports;
        this.chat = chat;
        this.gate = gate;
        this.messages = messages;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        gate.acquire(event.getPlayer().getUniqueId(),
                () -> messages.warning(LogTag.PERSISTENCE, "console.lease_degraded",
                        Map.of("player", event.getPlayer().getName())));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        teleports.cancelWarmup(event.getPlayer().getUniqueId());
        chat.remove(event.getPlayer().getUniqueId());
        if (gate.canWrite(event.getPlayer().getUniqueId())) {
            teams.handleQuit(event.getPlayer().getUniqueId());
        }
        gate.release(event.getPlayer().getUniqueId());
    }
}
