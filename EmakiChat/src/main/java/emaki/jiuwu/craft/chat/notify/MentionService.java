package emaki.jiuwu.craft.chat.notify;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.chat.config.AppConfig;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;

public final class MentionService {

    private static final Pattern MENTION = Pattern.compile("(?<![A-Za-z0-9_])@([A-Za-z0-9_]{1,16})");

    private final MessageAccess messages;
    private final Supplier<AppConfig> config;

    public MentionService(MessageAccess messages, Supplier<AppConfig> config) {
        this.messages = messages;
        this.config = config;
    }

    public void notifyMentions(Player sender, String channelId, String message) {
        if (!config.get().notifySection().mention() || message == null || message.isBlank()) {
            return;
        }
        Set<String> mentioned = new LinkedHashSet<>();
        Matcher matcher = MENTION.matcher(message);
        while (matcher.find()) {
            mentioned.add(matcher.group(1).toLowerCase(Locale.ROOT));
        }
        if (mentioned.isEmpty()) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getUniqueId().equals(sender.getUniqueId())) {
                continue;
            }
            if (!mentioned.contains(player.getName().toLowerCase(Locale.ROOT))) {
                continue;
            }
            if (!player.hasPermission("emakichat.notify.mention")) {
                continue;
            }
            messages.send(player, LogTag.CHAT, "notify.mention_received", Map.of(
                    "channel", channelId == null ? "私聊" : channelId,
                    "player", sender.getName(),
                    "message", message));
        }
    }
}
