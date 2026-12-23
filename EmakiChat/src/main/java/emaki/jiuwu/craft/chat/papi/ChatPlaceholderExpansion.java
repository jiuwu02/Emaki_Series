package emaki.jiuwu.craft.chat.papi;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.bukkit.OfflinePlayer;

import emaki.jiuwu.craft.chat.EmakiChatPlugin;
import emaki.jiuwu.craft.chat.config.AppConfig.ChannelDefinition;
import emaki.jiuwu.craft.chat.mute.MuteRecord;
import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.corelib.api.placeholder.AbstractEmakiPlaceholderExpansion;

public final class ChatPlaceholderExpansion extends AbstractEmakiPlaceholderExpansion {

    private static final long PERMANENT_MUTE = -1L;

    private final EmakiChatPlugin plugin;

    public ChatPlaceholderExpansion(EmakiChatPlugin plugin) {
        super(plugin);
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "emakichat";
    }

    @Override
    public String getAuthor() {
        return "JiuWu";
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        if (params == null || player == null || player.getUniqueId() == null) {
            return "";
        }
        UUID playerId = player.getUniqueId();
        ChannelDefinition channel = currentChannel(playerId);
        return switch (params.toLowerCase(Locale.ROOT)) {
            case "channel" -> channel == null ? "" : channel.id();
            case "channel_name" -> channel == null ? "" : MiniMessages.plainText(channel.display());
            case "muted" -> String.valueOf(mute(playerId, channel).isPresent());
            case "mute_remaining" -> String.valueOf(muteRemaining(playerId, channel));
            case "mute_reason" -> mute(playerId, channel).map(MuteRecord::reason).orElse("");
            case "cooldown_remaining" -> channel == null
                    ? "0"
                    : String.valueOf(plugin.chatService().cooldownRemainingSeconds(playerId, channel));
            default -> "";
        };
    }

    private ChannelDefinition currentChannel(UUID playerId) {
        String channelId = plugin.channelStateStore().get(playerId).currentChannel();
        if (channelId == null || channelId.isBlank()) {
            return null;
        }
        return plugin.channelRegistry().byId(channelId).orElse(null);
    }

    private Optional<MuteRecord> mute(UUID playerId, ChannelDefinition channel) {
        return plugin.muteService().activeMute(playerId, channel == null ? null : channel.id());
    }

    private long muteRemaining(UUID playerId, ChannelDefinition channel) {
        Optional<MuteRecord> mute = mute(playerId, channel);
        if (mute.isEmpty()) {
            return 0L;
        }
        MuteRecord record = mute.get();
        if (record.permanent()) {
            return PERMANENT_MUTE;
        }
        long remaining = (record.expiresAt() - System.currentTimeMillis() + 999L) / 1000L;
        return Math.max(0L, remaining);
    }
}
