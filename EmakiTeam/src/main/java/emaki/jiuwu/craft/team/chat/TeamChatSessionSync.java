package emaki.jiuwu.craft.team.chat;

import java.util.UUID;

import org.bukkit.Bukkit;

import emaki.jiuwu.craft.chat.api.EmakiChatApi;

public final class TeamChatSessionSync {

    private final String prefix;

    public TeamChatSessionSync(String prefix) {
        this.prefix = prefix == null || prefix.isBlank() ? "team" : prefix.trim();
    }

    public String chatIdOf(UUID teamId) {
        return teamId == null ? "" : prefix + "_" + teamId;
    }

    public boolean available() {
        return Bukkit.getPluginManager().isPluginEnabled("EmakiChat") && EmakiChatApi.available();
    }
}
