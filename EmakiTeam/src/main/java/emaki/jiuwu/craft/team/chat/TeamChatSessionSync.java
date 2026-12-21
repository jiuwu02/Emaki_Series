package emaki.jiuwu.craft.team.chat;

import java.util.UUID;
import java.util.LinkedHashSet;
import java.util.Set;

import org.bukkit.Bukkit;

import emaki.jiuwu.craft.chat.api.EmakiChatApi;

public final class TeamChatSessionSync {

    private final String prefix;
    private final Set<String> registeredChatIds = new LinkedHashSet<>();

    public TeamChatSessionSync(String prefix) {
        this.prefix = prefix == null || prefix.isBlank() ? "team" : prefix.trim();
    }

    public String chatIdOf(UUID teamId) {
        return teamId == null ? "" : prefix + "_" + teamId;
    }

    public boolean available() {
        return Bukkit.getPluginManager().isPluginEnabled("EmakiChat") && EmakiChatApi.available();
    }

    public void rememberRegistered(String chatId) {
        if (chatId != null && !chatId.isBlank()) {
            registeredChatIds.add(chatId);
        }
    }

    public void forgetRegistered(String chatId) {
        registeredChatIds.remove(chatId);
    }

    public Set<String> registeredChatIds() {
        return Set.copyOf(registeredChatIds);
    }

    public void clearRegistered() {
        registeredChatIds.clear();
    }
}
