package emaki.jiuwu.craft.dungeon.chat;

import java.util.UUID;

import org.bukkit.entity.Player;

public interface ChatBackend {

    String id();

    boolean available();

    boolean capabilityGap(String capability);

    String sessionIdOf(UUID playerId);

    boolean joinSession(Player player, String sessionId);

    boolean leaveSession(Player player, String sessionId);

    boolean sendToSession(Player player, String sessionId, String plainMessage);

    void close();
}
