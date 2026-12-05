package emaki.jiuwu.craft.team.chat;

import java.util.UUID;

import org.bukkit.entity.Player;

final class BuiltinTeamChatBackend implements TeamChatBackend {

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
    public boolean send(Player sender, UUID teamId, String teamName, String plainMessage) {
        return false;
    }

    @Override
    public void close() {
    }
}
