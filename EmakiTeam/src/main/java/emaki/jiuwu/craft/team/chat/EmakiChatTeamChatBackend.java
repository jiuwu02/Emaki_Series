package emaki.jiuwu.craft.team.chat;

import java.util.UUID;

import org.bukkit.entity.Player;

import emaki.jiuwu.craft.chat.api.EmakiChatApi;
import emaki.jiuwu.craft.chat.api.message.ChatMessage;
import emaki.jiuwu.craft.chat.api.result.Result;
import emaki.jiuwu.craft.chat.api.session.ChatSessionView;

final class EmakiChatTeamChatBackend implements TeamChatBackend {

    static final String ID = "emakichat";

    private final TeamChatSessionSync sessions;

    EmakiChatTeamChatBackend(TeamChatSessionSync sessions) {
        this.sessions = sessions;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean available() {
        return sessions != null && sessions.available();
    }

    @Override
    public boolean capabilityGap(String capability) {
        return false;
    }

    @Override
    public boolean send(Player sender, UUID teamId, String teamName, String plainMessage) {
        if (sender == null || teamId == null || plainMessage == null || plainMessage.isEmpty()
                || sessions == null || !sessions.available()) {
            return false;
        }
        String chatId = sessions.chatIdOf(teamId);
        Result<ChatSessionView> view = EmakiChatApi.sessions().session(chatId);
        if (view == null || !view.success() || view.value() == null || !view.value().enabled()) {
            return false;
        }
        Result<ChatMessage> queued = EmakiChatApi.messages()
                .enqueue(chatId, sender.getUniqueId(), sender.getName(), plainMessage, 0L);
        return queued != null && queued.success();
    }

    @Override
    public void close() {
    }
}
