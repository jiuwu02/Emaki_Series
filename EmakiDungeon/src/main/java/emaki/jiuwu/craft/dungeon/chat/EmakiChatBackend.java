package emaki.jiuwu.craft.dungeon.chat;

import java.util.UUID;

import org.bukkit.entity.Player;

import emaki.jiuwu.craft.chat.api.EmakiChatApi;
import emaki.jiuwu.craft.chat.api.message.ChatMessage;
import emaki.jiuwu.craft.chat.api.result.Result;
import emaki.jiuwu.craft.chat.api.session.ChatSessionView;

final class EmakiChatBackend implements ChatBackend {

    static final String ID = "emakichat";

    private static final String GAP_LEAVE_SESSION = "leave_session";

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
        return GAP_LEAVE_SESSION.equals(capability);
    }

    @Override
    public String sessionIdOf(UUID playerId) {
        if (playerId == null || !EmakiChatApi.available()) {
            return "";
        }
        Result<ChatSessionView> view = EmakiChatApi.sessions().session(ID);
        return view != null && view.success() && view.value() != null ? view.value().chatId() : "";
    }

    @Override
    public boolean joinSession(Player player, String sessionId) {
        if (player == null || sessionId == null || sessionId.isEmpty() || !EmakiChatApi.available()) {
            return false;
        }
        Result<ChatSessionView> view = EmakiChatApi.sessions().session(sessionId);
        return view != null && view.success() && view.value() != null && view.value().enabled();
    }

    @Override
    public boolean leaveSession(Player player, String sessionId) {
        return false;
    }

    @Override
    public boolean sendToSession(Player player, String sessionId, String plainMessage) {
        if (player == null || sessionId == null || sessionId.isEmpty() || !EmakiChatApi.available()) {
            return false;
        }
        Result<ChatMessage> queued = EmakiChatApi.messages()
                .enqueue(sessionId, player.getUniqueId(), player.getName(), plainMessage, 0L);
        return queued != null && queued.success();
    }

    @Override
    public void close() {
    }
}
