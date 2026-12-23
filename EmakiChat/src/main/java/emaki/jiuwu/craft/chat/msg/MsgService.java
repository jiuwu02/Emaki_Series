package emaki.jiuwu.craft.chat.msg;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.chat.audit.AuditService;
import emaki.jiuwu.craft.chat.config.AppConfig;
import emaki.jiuwu.craft.chat.filter.FilterService;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;

public final class MsgService {

    private final PlayerMsgStateStore store;
    private final FilterService filterService;
    private final AuditService audit;
    private final MessageAccess messages;
    private final Supplier<AppConfig> config;
    private final Set<UUID> socialSpies = ConcurrentHashMap.newKeySet();
    private final ConcurrentMap<UUID, Player> byUuid = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Player> byName = new ConcurrentHashMap<>();

    public MsgService(PlayerMsgStateStore store, FilterService filterService, AuditService audit,
            MessageAccess messages, Supplier<AppConfig> config) {
        this.store = store;
        this.filterService = filterService;
        this.audit = audit;
        this.messages = messages;
        this.config = config;
    }

    public void track(Player player) {
        byUuid.put(player.getUniqueId(), player);
        byName.put(player.getName().toLowerCase(java.util.Locale.ROOT), player);
    }

    public void untrack(Player player) {
        byUuid.remove(player.getUniqueId());
        byName.remove(player.getName().toLowerCase(java.util.Locale.ROOT), player);
    }

    public Player resolveOnline(String name) {
        return name == null ? null : byName.get(name.toLowerCase(java.util.Locale.ROOT));
    }

    public PlayerMsgState stateOf(UUID player) {
        return store.get(player);
    }

    public boolean sendFromCommand(CommandSender sender, String targetName, String text) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, LogTag.CHAT, "msg.player_only", Map.of());
            return true;
        }
        Player target = resolveOnline(targetName);
        if (target == null) {
            messages.send(sender, LogTag.CHAT, "msg.target_offline", Map.of("target", targetName));
            return true;
        }
        deliverPrivate(player, target, text);
        return true;
    }

    public boolean replyFromCommand(CommandSender sender, String text) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, LogTag.CHAT, "msg.player_only", Map.of());
            return true;
        }
        UUID lastReply = store.get(player.getUniqueId()).lastReply();
        if (lastReply == null) {
            messages.send(sender, LogTag.CHAT, "msg.reply_no_target", Map.of());
            return true;
        }
        Player target = byUuid.get(lastReply);
        if (target == null) {
            messages.send(sender, LogTag.CHAT, "msg.target_offline", Map.of("target", lastReply.toString()));
            return true;
        }
        deliverPrivate(player, target, text);
        return true;
    }

    public void deliverPrivate(Player sender, Player target, String text) {
        String message = text == null ? "" : text;
        UUID senderId = sender.getUniqueId();
        UUID targetId = target.getUniqueId();
        if (!sender.hasPermission("emakichat.msg")) {
            messages.send(sender, LogTag.CHAT, "msg.no_permission", Map.of());
            return;
        }
        PlayerMsgState senderState = store.get(senderId);
        PlayerMsgState targetState = store.get(targetId);
        if (senderState.ignored().contains(targetId)) {
            messages.send(sender, LogTag.CHAT, "msg.you_ignored", Map.of("target", target.getName()));
            return;
        }
        if (targetState.ignored().contains(senderId) && !sender.hasPermission("emakichat.msg.bypass")) {
            messages.send(sender, LogTag.CHAT, "msg.target_ignored", Map.of("target", target.getName()));
            return;
        }
        if (!targetState.receiveEnabled() && !sender.hasPermission("emakichat.msg.bypass")) {
            messages.send(sender, LogTag.CHAT, "msg.target_off", Map.of("target", target.getName()));
            return;
        }
        if (!sender.hasPermission("emakichat.bypass.filter")
                && !filterService.process(sender, null, message, 0)) {
            audit.logL3("msg.blocked", senderId.toString(), targetId.toString(), "过滤拦截");
            return;
        }
        String from = escape(sender.getName());
        String to = escape(target.getName());
        String body = escape(message);
        messages.sendComponent(sender, messages.render(config.get().msgSection().formatTo()
                .replace("%from%", from).replace("%to%", to).replace("%message%", body)));
        messages.sendComponent(target, messages.render(config.get().msgSection().formatFrom()
                .replace("%from%", from).replace("%to%", to).replace("%message%", body)));
        store.update(senderId, sender.getName(), state -> state.withLastReply(targetId));
        store.update(targetId, target.getName(), state -> state.withLastReply(senderId));
        audit.logL3("msg.send", senderId.toString(), targetId.toString(), "");
        if (!socialSpies.isEmpty()) {
            String spyLine = config.get().msgSection().formatSocialspy()
                    .replace("%from%", from).replace("%to%", to).replace("%message%", body);
            for (UUID spyId : socialSpies) {
                Player spy = byUuid.get(spyId);
                if (spy != null && !spyId.equals(senderId) && !spyId.equals(targetId)) {
                    messages.sendComponent(spy, messages.render(spyLine));
                }
            }
        }
    }

    public boolean toggleIgnore(CommandSender sender, String targetName) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, LogTag.CHAT, "msg.player_only", Map.of());
            return false;
        }
        Player target = resolveOnline(targetName);
        if (target == null) {
            messages.send(sender, LogTag.CHAT, "msg.target_offline", Map.of("target", targetName));
            return false;
        }
        if (target.getUniqueId().equals(player.getUniqueId())) {
            messages.send(sender, LogTag.CHAT, "msg.ignore_self", Map.of());
            return false;
        }
        boolean[] nowIgnored = new boolean[1];
        store.update(player.getUniqueId(), player.getName(), state -> {
            PlayerMsgState next = state.withIgnoreToggled(target.getUniqueId());
            nowIgnored[0] = next.ignored().contains(target.getUniqueId());
            return next;
        });
        audit.logL3("msg.ignore", player.getUniqueId().toString(), target.getUniqueId().toString(),
                nowIgnored[0] ? "加入忽略" : "移出忽略");
        messages.send(player, LogTag.CHAT, nowIgnored[0] ? "msg.ignore_added" : "msg.ignore_removed",
                Map.of("target", target.getName()));
        return true;
    }

    public boolean toggleReceive(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, LogTag.CHAT, "msg.player_only", Map.of());
            return false;
        }
        boolean[] nowEnabled = new boolean[1];
        store.update(player.getUniqueId(), player.getName(), state -> {
            PlayerMsgState next = state.withReceiveToggled();
            nowEnabled[0] = next.receiveEnabled();
            return next;
        });
        messages.send(player, LogTag.CHAT, nowEnabled[0] ? "msg.toggle_on" : "msg.toggle_off", Map.of());
        return true;
    }

    public boolean toggleSpy(Player player) {
        boolean enabled;
        if (!socialSpies.remove(player.getUniqueId())) {
            socialSpies.add(player.getUniqueId());
            enabled = true;
        } else {
            enabled = false;
        }
        messages.send(player, LogTag.CHAT, enabled ? "msg.spy_on" : "msg.spy_off", Map.of());
        return enabled;
    }

    private static String escape(String value) {
        return value == null ? "" : value.replace("<", "\\<");
    }
}
