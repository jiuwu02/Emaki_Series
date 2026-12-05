package emaki.jiuwu.craft.dungeon.chat;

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

final class CarbonChatBackend implements ChatBackend {

    static final String ID = "carbonchat";

    private static final long TIMEOUT_MILLIS = 2000L;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean available() {
        return carbon() != null;
    }

    @Override
    public boolean capabilityGap(String capability) {
        return false;
    }

    @Override
    public String sessionIdOf(UUID playerId) {
        CarbonPlayer player = carbonPlayer(playerId);
        if (player == null) {
            return "";
        }
        ChatChannel channel = player.selectedChannel();
        return channel == null ? "" : channel.key().asString();
    }

    @Override
    public boolean joinSession(Player player, String sessionId) {
        CarbonPlayer carbonPlayer = carbonPlayer(player == null ? null : player.getUniqueId());
        ChatChannel channel = channelOf(sessionId);
        if (carbonPlayer == null || channel == null) {
            return false;
        }
        carbonPlayer.joinChannel(channel);
        carbonPlayer.selectedChannel(channel);
        return true;
    }

    @Override
    public boolean leaveSession(Player player, String sessionId) {
        CarbonPlayer carbonPlayer = carbonPlayer(player == null ? null : player.getUniqueId());
        ChatChannel channel = channelOf(sessionId);
        if (carbonPlayer == null || channel == null) {
            return false;
        }
        carbonPlayer.leaveChannel(channel);
        return true;
    }

    @Override
    public boolean sendToSession(Player player, String sessionId, String plainMessage) {
        CarbonPlayer carbonPlayer = carbonPlayer(player == null ? null : player.getUniqueId());
        ChatChannel channel = channelOf(sessionId);
        if (carbonPlayer == null || channel == null || plainMessage == null || plainMessage.isEmpty()) {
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

    private static ChatChannel channelOf(String sessionId) {
        CarbonChat chat = carbon();
        if (chat == null || sessionId == null || sessionId.isEmpty()) {
            return null;
        }
        try {
            return chat.channelRegistry().channel(Key.key(sessionId));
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
