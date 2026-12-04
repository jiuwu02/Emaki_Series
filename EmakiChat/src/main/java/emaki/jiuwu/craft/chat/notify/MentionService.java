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
import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.corelib.service.MessageService;

/**
 * 被提及通知 (FR-24): 解析消息中的 {@code @玩家名} 并通知被提及者。
 *
 * <p>解析不区分大小写; 边界字符判定: {@code @} 前不得是字母/数字/下划线, 后缀按
 * 玩家名字符集 {@code [A-Za-z0-9_]{1,16}} 截取, 保证 {@code a@name} 这类中间贴合不算提及。
 * 仅通知在线、持 {@code emakichat.notify.mention} 权限且不是发送者本人的玩家。</p>
 */
public final class MentionService {

    private static final Pattern MENTION = Pattern.compile("(?<![A-Za-z0-9_])@([A-Za-z0-9_]{1,16})");

    private final MessageService messages;
    private final Supplier<AppConfig> config;

    public MentionService(MessageService messages, Supplier<AppConfig> config) {
        this.messages = messages;
        this.config = config;
    }

    /**
     * 解析并发送提及通知 (消息投递成功后调用)。
     *
     * @param sender    发送者
     * @param channelId 频道 id, 私聊传 {@code null}
     * @param message   消息原文
     */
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
