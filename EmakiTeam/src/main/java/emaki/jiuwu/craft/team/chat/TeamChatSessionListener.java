package emaki.jiuwu.craft.team.chat;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import emaki.jiuwu.craft.chat.api.EmakiChatApi;
import emaki.jiuwu.craft.chat.api.result.Result;
import emaki.jiuwu.craft.chat.api.session.ChatScope;
import emaki.jiuwu.craft.chat.api.session.ChatSessionView;
import emaki.jiuwu.craft.team.api.TeamMemberView;
import emaki.jiuwu.craft.team.api.TeamSnapshot;
import emaki.jiuwu.craft.team.api.event.TeamCreateEvent;
import emaki.jiuwu.craft.team.api.event.TeamDisbandEvent;
import emaki.jiuwu.craft.team.api.event.TeamSnapshotChangedEvent;

public final class TeamChatSessionListener implements Listener {

    private final TeamChatSessionSync sessions;

    public TeamChatSessionListener(TeamChatSessionSync sessions) {
        this.sessions = sessions;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCreate(TeamCreateEvent event) {
        if (sessions == null || !sessions.available() || event.teamId() == null) {
            return;
        }
        String chatId = sessions.chatIdOf(event.teamId());
        EmakiChatApi.sessions().register(chatId, "", ChatScope.members());
        sessions.rememberRegistered(chatId);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSnapshotChanged(TeamSnapshotChangedEvent event) {
        if (sessions == null || !sessions.available()) {
            return;
        }
        TeamSnapshot snapshot = event.snapshot();
        if (snapshot == null || snapshot.isEmpty()) {
            return;
        }
        String chatId = sessions.chatIdOf(snapshot.teamId());
        Result<ChatSessionView> view = EmakiChatApi.sessions().session(chatId);
        if (view == null || !view.success()) {
            EmakiChatApi.sessions().register(chatId, snapshot.name(), ChatScope.members());
            sessions.rememberRegistered(chatId);
        }
        EmakiChatApi.sessions().setMembers(chatId, memberIds(snapshot));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDisband(TeamDisbandEvent event) {
        if (sessions == null || !sessions.available()) {
            return;
        }
        String chatId = sessions.chatIdOf(event.teamId());
        EmakiChatApi.sessions().unregister(chatId);
        sessions.forgetRegistered(chatId);
    }

    private static Set<UUID> memberIds(TeamSnapshot snapshot) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (TeamMemberView member : snapshot.members()) {
            ids.add(member.playerId());
        }
        return ids;
    }
}
