package emaki.jiuwu.craft.team.chat;

import java.util.UUID;

import org.bukkit.entity.Player;

import emaki.jiuwu.craft.chat.api.EmakiChatApi;
import emaki.jiuwu.craft.chat.api.message.ChatMessage;
import emaki.jiuwu.craft.chat.api.result.Result;
import emaki.jiuwu.craft.chat.api.session.ChatSessionView;

final class EmakiChatTeamChatBackend implements TeamChatBackend {

    static final String ID = "emakichat";

    private final String sessionId;

    EmakiChatTeamChatBackend(String sessionId) {
        this.sessionId = sessionId == null || sessionId.isEmpty() ? "team" : sessionId;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean available() {
        return EmakiChatApi.available();
    }

    @Override
    public boolean capabilityGap(String capability) {
        return false;
    }

    @Override
    public boolean send(Player sender, UUID teamId, String teamName, String plainMessage) {
        if (sender == null || plainMessage == null || plainMessage.isEmpty() || !EmakiChatApi.available()) {
            return false;
        }
        Result<ChatSessionView> view = EmakiChatApi.sessions().session(sessionId);
        if (view == null || !view.success() || view.value() == null || !view.value().enabled()) {
            return false;
        }
        Result<ChatMessage> queued = EmakiChatApi.messages()
                .enqueue(sessionId, sender.getUniqueId(), sender.getName(), plainMessage, 0L);
        return queued != null && queued.success();
    }

    @Override
    public void close() {
    }
}
