package emaki.jiuwu.craft.team.chat;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.bukkit.entity.Player;

import net.draycia.carbon.api.CarbonChat;
import net.draycia.carbon.api.CarbonChatProvider;
import net.draycia.carbon.api.channels.ChatChannel;
import net.draycia.carbon.api.users.CarbonPlayer;
import net.kyori.adventure.key.Key;

final class CarbonChatTeamChatBackend implements TeamChatBackend {

    static final String ID = "carbonchat";

    private static final long TIMEOUT_MILLIS = 2000L;

    private final String channelId;

    CarbonChatTeamChatBackend(String channelId) {
        this.channelId = channelId == null || channelId.isEmpty() ? "team" : channelId;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean available() {
        return carbon() != null && channel() != null;
    }

    @Override
    public boolean capabilityGap(String capability) {
        return false;
    }

    @Override
    public boolean send(Player sender, UUID teamId, String teamName, String plainMessage) {
        if (sender == null || plainMessage == null || plainMessage.isEmpty()) {
            return false;
        }
        CarbonPlayer carbonPlayer = carbonPlayer(sender.getUniqueId());
        if (carbonPlayer == null) {
            return false;
        }
        carbonPlayer.sendMessageAsPlayer(plainMessage);
        return true;
    }

    @Override
    public void close() {
    }

    private static CarbonChat carbon() {
        try {
            return CarbonChatProvider.carbonChat();
        } catch (RuntimeException | LinkageError exception) {
            return null;
        }
    }

    private ChatChannel channel() {
        CarbonChat chat = carbon();
        if (chat == null) {
            return null;
        }
        try {
            return chat.channelRegistry().channel(Key.key(channelId));
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private static CarbonPlayer carbonPlayer(UUID playerId) {
        CarbonChat chat = carbon();
        if (chat == null || playerId == null) {
            return null;
        }
        try {
            CompletableFuture<? extends CarbonPlayer> future = chat.userManager().user(playerId);
            return future.get(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return null;
        } catch (RuntimeException | ExecutionException | TimeoutException exception) {
            return null;
        }
    }
}
