package emaki.jiuwu.craft.team.chat;

import java.util.UUID;

import org.bukkit.entity.Player;

public interface TeamChatBackend {

    String id();

    boolean available();

    boolean capabilityGap(String capability);

    boolean send(Player sender, UUID teamId, String teamName, String plainMessage);

    void close();
}
