package emaki.jiuwu.craft.dungeon.chat;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Bukkit;

import emaki.jiuwu.craft.chat.api.EmakiChatApi;
import emaki.jiuwu.craft.chat.api.result.Result;
import emaki.jiuwu.craft.chat.api.session.ChatScope;
import emaki.jiuwu.craft.chat.api.session.ChatSessionView;
import emaki.jiuwu.craft.dungeon.party.Party;

public final class DungeonChatSessionSync {

    private final String prefix;

    public DungeonChatSessionSync(String prefix) {
        this.prefix = prefix == null || prefix.isBlank() ? "dungeon" : prefix.trim();
    }

    public String chatIdOf(UUID partyId) {
        return partyId == null ? "" : prefix + "_" + partyId;
    }

    public boolean available() {
        return Bukkit.getPluginManager().isPluginEnabled("EmakiChat") && EmakiChatApi.available();
    }

    public void onPartyChanged(Party party) {
        if (party == null || !available()) {
            return;
        }
        String chatId = chatIdOf(party.id());
        Result<ChatSessionView> view = EmakiChatApi.sessions().session(chatId);
        if (view == null || !view.success()) {
            EmakiChatApi.sessions().register(chatId, "", ChatScope.members());
        }
        EmakiChatApi.sessions().setMembers(chatId, memberIds(party));
    }

    public void onPartyDissolved(UUID partyId) {
        if (partyId == null || !available()) {
            return;
        }
        EmakiChatApi.sessions().unregister(chatIdOf(partyId));
    }

    public void onPartiesLoaded(Collection<Party> parties) {
        if (parties == null || !available()) {
            return;
        }
        for (Party party : parties) {
            onPartyChanged(party);
        }
    }

    private static Set<UUID> memberIds(Party party) {
        Set<UUID> ids = new LinkedHashSet<>(party.members());
        ids.remove(null);
        return ids;
    }
}
