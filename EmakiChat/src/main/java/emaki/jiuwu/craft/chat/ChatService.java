package emaki.jiuwu.craft.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.entity.Player;

import emaki.jiuwu.craft.chat.audit.AuditService;
import emaki.jiuwu.craft.chat.channel.ChannelRegistry;
import emaki.jiuwu.craft.chat.config.AppConfig;
import emaki.jiuwu.craft.chat.config.AppConfig.ChannelDefinition;
import emaki.jiuwu.craft.chat.filter.FilterService;
import emaki.jiuwu.craft.chat.mute.MuteRecord;
import emaki.jiuwu.craft.chat.mute.MuteService;
import emaki.jiuwu.craft.chat.notify.MentionService;
import emaki.jiuwu.craft.chat.routing.RoutingEngine;
import emaki.jiuwu.craft.chat.state.PlayerChannelStateStore;
import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.corelib.service.MessageService;

/**
 * 聊天流程编排：快捷前缀解析、禁言拦截、违禁词过滤、当前频道路由、单次发送、切换、
 * 接收开关、冷却与提及通知。
 *
 * <p>单次发送（FR-10）不改变当前频道；快捷前缀（FR-11）命中即投递到对应频道且不切换；
 * 接收开关（FR-12）落到 {@link PlayerChannelStateStore}（重启保持）。</p>
 */
public final class ChatService {

    private final ChannelRegistry registry;
    private final PlayerChannelStateStore stateStore;
    private final RoutingEngine routing;
    private final MessageService messages;
    private final java.util.function.Supplier<AppConfig> config;
    private final MuteService muteService;
    private final FilterService filterService;
    private final MentionService mentionService;
    private final AuditService audit;
    private final Map<String, Long> cooldowns = new ConcurrentHashMap<>();

    public ChatService(ChannelRegistry registry, PlayerChannelStateStore stateStore, RoutingEngine routing,
            MessageService messages, java.util.function.Supplier<AppConfig> config,
            MuteService muteService, FilterService filterService, MentionService mentionService,
            AuditService audit) {
        this.registry = registry;
        this.stateStore = stateStore;
        this.routing = routing;
        this.messages = messages;
        this.config = config;
        this.muteService = muteService;
        this.filterService = filterService;
        this.mentionService = mentionService;
        this.audit = audit;
    }

    /** 聊天事件入口：解析目标频道（快捷前缀优先）并投递。 */
    public void handleChat(Player sender, String rawMessage) {
        String message = rawMessage == null ? "" : rawMessage;
        String target = message;
        ChannelDefinition channel = null;
        for (Map.Entry<String, String> prefix : config.get().routing().prefixes().entrySet()) {
            if (message.startsWith(prefix.getKey())) {
                channel = registry.byId(prefix.getValue()).orElse(null);
                target = message.substring(prefix.getKey().length());
                break;
            }
        }
        if (channel == null) {
            channel = registry.byId(stateStore.get(sender.getUniqueId()).currentChannel()).orElse(null);
        }
        if (channel == null) {
            messages.send(sender, LogTag.CHAT, "chat.no_channel", Map.of());
            return;
        }
        if (!channel.enabled()) {
            messages.send(sender, LogTag.CHAT, "chat.channel_disabled", Map.of("channel", channel.id()));
            return;
        }
        if (channel.permission() != null && !channel.permission().isBlank()
                && !sender.hasPermission(channel.permission()) && !sender.hasPermission("emakichat.bypass.cooldown")) {
            messages.send(sender, LogTag.CHAT, "chat.no_permission", Map.of("channel", channel.id()));
            return;
        }
        if (coolingDown(sender, channel)) {
            messages.send(sender, LogTag.CHAT, "chat.cooldown", Map.of("channel", channel.id()));
            return;
        }
        if (target.length() > config.get().routing().maxLength()) {
            messages.send(sender, LogTag.CHAT, "chat.too_long", Map.of("max", config.get().routing().maxLength()));
            return;
        }
        // 禁言拦截 (FR-15: 全局与频道作用域并集)
        if (!sender.hasPermission("emakichat.bypass.mute")) {
            Optional<MuteRecord> mute = muteService.activeMute(sender.getUniqueId(), channel.id());
            if (mute.isPresent()) {
                sendMuteNotice(sender, mute.get());
                return;
            }
        }
        // L4 公屏正文 (3.6: 被过滤拦截的消息同样记正文, L2 以 contentRef 引用)
        long contentRef = audit.logL4("chat.message", sender.getUniqueId().toString(), channel.id(), target);
        // 违禁词过滤 (FR-19: 处置合并后执行一次)
        if (!sender.hasPermission("emakichat.bypass.filter")
                && !filterService.process(sender, channel.id(), target, contentRef)) {
            return;
        }
        routing.deliver(sender, channel, target);
        // 被提及通知 (FR-24)
        mentionService.notifyMentions(sender, channel.id(), target);
    }

    private void sendMuteNotice(Player sender, MuteRecord record) {
        if (record.permanent()) {
            messages.send(sender, LogTag.CHAT, "mute.muted_permanent",
                    Map.of("reason", displayReason(record.reason())));
        } else if ("channel".equals(record.scopeType())) {
            messages.send(sender, LogTag.CHAT, "mute.muted_channel", Map.of(
                    "channel", record.scopeChannel(),
                    "reason", displayReason(record.reason()),
                    "duration", muteService.remaining(record)));
        } else {
            messages.send(sender, LogTag.CHAT, "mute.muted_global", Map.of(
                    "reason", displayReason(record.reason()),
                    "duration", muteService.remaining(record)));
        }
    }

    private static String displayReason(String reason) {
        return reason == null || reason.isBlank() ? "-" : reason;
    }

    /** 切换当前频道（FR-09）。 */
    public boolean switchChannel(Player sender, String channelId) {
        ChannelDefinition channel = registry.byId(channelId).orElse(null);
        if (channel == null || !channel.enabled()) {
            messages.send(sender, LogTag.CHAT, "chat.channel_unavailable", Map.of("channel", channelId));
            return false;
        }
        stateStore.setCurrentChannel(sender.getUniqueId(), sender.getName(), channelId);
        messages.send(sender, LogTag.CHAT, "chat.switched", Map.of("channel", channel.display()));
        return true;
    }

    /** 单次发送到指定频道，不切换当前频道（FR-10）。 */
    public boolean sendOnce(Player sender, String channelId, String message) {
        ChannelDefinition channel = registry.byId(channelId).orElse(null);
        if (channel == null || !channel.enabled()) {
            messages.send(sender, LogTag.CHAT, "chat.channel_unavailable", Map.of("channel", channelId));
            return false;
        }
        routing.deliver(sender, channel, message);
        return true;
    }

    /** 翻转频道接收开关（FR-12）。 */
    public boolean toggleReceive(Player sender, String channelId) {
        if (registry.byId(channelId).isEmpty()) {
            messages.send(sender, LogTag.CHAT, "chat.channel_unavailable", Map.of("channel", channelId));
            return false;
        }
        stateStore.toggleHidden(sender.getUniqueId(), sender.getName(), channelId);
        boolean hidden = stateStore.get(sender.getUniqueId()).hidden(channelId);
        messages.send(sender, LogTag.CHAT, hidden ? "chat.receive_off" : "chat.receive_on",
                Map.of("channel", channelId));
        return true;
    }

    /** 列出对该玩家可见的频道。 */
    public List<ChannelDefinition> listVisible(Player viewer) {
        List<ChannelDefinition> result = new ArrayList<>();
        for (ChannelDefinition channel : registry.snapshot().values()) {
            if (channel.enabled()) {
                result.add(channel);
            }
        }
        return result;
    }

    private boolean coolingDown(Player sender, ChannelDefinition channel) {
        if (channel.cooldown() <= 0 || sender.hasPermission("emakichat.bypass.cooldown")) {
            return false;
        }
        String key = sender.getUniqueId() + ":" + channel.id();
        long now = System.currentTimeMillis();
        Long last = cooldowns.get(key);
        if (last != null && now - last < channel.cooldown() * 1000L) {
            return true;
        }
        cooldowns.put(key, now);
        return false;
    }
}
