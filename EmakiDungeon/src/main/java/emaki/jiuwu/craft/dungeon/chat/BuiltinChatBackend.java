package emaki.jiuwu.craft.dungeon.chat;

import java.util.UUID;

import org.bukkit.entity.Player;

final class BuiltinChatBackend implements ChatBackend {

    static final String ID = "default";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public boolean capabilityGap(String capability) {
        return false;
    }

    @Override
    public String sessionIdOf(UUID playerId) {
        return "";
    }

    @Override
    public boolean joinSession(Player player, String sessionId) {
        return false;
    }

    @Override
    public boolean leaveSession(Player player, String sessionId) {
        return false;
    }

    @Override
    public boolean sendToSession(Player player, String sessionId, String plainMessage) {
        return false;
    }

    @Override
    public void close() {
    }
}
