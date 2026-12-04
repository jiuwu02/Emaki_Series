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
import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.corelib.service.MessageService;

/**
 * 私聊链路 (FR-33 至 FR-39): 投递、格式化、回复、忽略、隐私开关、审核与社会窥视。
 *
 * <p>线程安全: 在线玩家快照 ({@code track/untrack} 维护) 与状态读写全为并发容器,
 * 投递走 Adventure (线程安全), 审计走非阻塞队列, 因此第一层命令入口与第二层
 * {@code CommandMapGuard} 拦截器 (任意线程) 可共用 {@link #deliverPrivate}。</p>
 *
 * <p>规则: 忽略名单双向不可达 (FR-36); 隐私开关关闭拒收 (FR-37, {@code emakichat.msg.bypass}
 * 可穿透); 审核复用公屏过滤流水线且处置一致 (FR-38), 私聊原文不进审计正文 (L3 只记事件)。</p>
 */
public final class MsgService {

    private final PlayerMsgStateStore store;
    private final FilterService filterService;
    private final AuditService audit;
    private final MessageService messages;
    private final Supplier<AppConfig> config;
    private final Set<UUID> socialSpies = ConcurrentHashMap.newKeySet();
    private final ConcurrentMap<UUID, Player> byUuid = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Player> byName = new ConcurrentHashMap<>();

    public MsgService(PlayerMsgStateStore store, FilterService filterService, AuditService audit,
            MessageService messages, Supplier<AppConfig> config) {
        this.store = store;
        this.filterService = filterService;
        this.audit = audit;
        this.messages = messages;
        this.config = config;
    }

    /** 登记在线玩家到线程安全快照 (join)。 */
    public void track(Player player) {
        byUuid.put(player.getUniqueId(), player);
        byName.put(player.getName().toLowerCase(java.util.Locale.ROOT), player);
    }

    /** 移出在线快照 (quit)。 */
    public void untrack(Player player) {
        byUuid.remove(player.getUniqueId());
        byName.remove(player.getName().toLowerCase(java.util.Locale.ROOT), player);
    }

    /** 按名字解析在线玩家 (线程安全, 供任意线程入口使用)。 */
    public Player resolveOnline(String name) {
        return name == null ? null : byName.get(name.toLowerCase(java.util.Locale.ROOT));
    }

    /** {@return 私聊接收快照判定所需的玩家状态 (无锁读)} */
    public PlayerMsgState stateOf(UUID player) {
        return store.get(player);
    }

    /**
     * 第一层命令入口: /msg /tell /w 与插件代发的统一发送。
     *
     * @return 是否已处理 (false 表示目标不可用, 调用方给默认提示)
     */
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

    /** 回复最近对端 (FR-35 三轮往返指向正确, 重启后不丢)。 */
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

    /**
     * 私聊核心投递 (第一层与第二层共用, 任意线程可入)。
     */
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
        // FR-36: 忽略名单双向不可达
        if (senderState.ignored().contains(targetId)) {
            messages.send(sender, LogTag.CHAT, "msg.you_ignored", Map.of("target", target.getName()));
            return;
        }
        if (targetState.ignored().contains(senderId) && !sender.hasPermission("emakichat.msg.bypass")) {
            messages.send(sender, LogTag.CHAT, "msg.target_ignored", Map.of("target", target.getName()));
            return;
        }
        // FR-37: 隐私开关
        if (!targetState.receiveEnabled() && !sender.hasPermission("emakichat.msg.bypass")) {
            messages.send(sender, LogTag.CHAT, "msg.target_off", Map.of("target", target.getName()));
            return;
        }
        // FR-38: 审核复用公屏流水线, 处置一致; 私聊无 L4 正文 (contentRef=0)
        if (!sender.hasPermission("emakichat.bypass.filter")
                && !filterService.process(sender, null, message, 0)) {
            audit.logL3("msg.blocked", senderId.toString(), targetId.toString(), "过滤拦截");
            return;
        }
        // FR-34: 双方文案与角色一致, 占位符替换
        String from = escape(sender.getName());
        String to = escape(target.getName());
        String body = escape(message);
        messages.sendComponent(sender, messages.render(config.get().msgSection().formatTo()
                .replace("%from%", from).replace("%to%", to).replace("%message%", body)));
        messages.sendComponent(target, messages.render(config.get().msgSection().formatFrom()
                .replace("%from%", from).replace("%to%", to).replace("%message%", body)));
        // FR-35: 双向记录最近对端
        store.update(senderId, sender.getName(), state -> state.withLastReply(targetId));
        store.update(targetId, target.getName(), state -> state.withLastReply(senderId));
        // L3 审计 (FR-38: 原文不进审计正文)
        audit.logL3("msg.send", senderId.toString(), targetId.toString(), "");
        // 社会窥视 (emakichat.mod.spy)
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

    /** 切换忽略名单 (FR-36); 返回切换后是否处于忽略状态。 */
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

    /** 翻转私聊接收开关 (FR-37); 返回切换后是否开启接收。 */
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

    /** 翻转社会窥视 (内存态, 不持久化); 返回切换后是否开启。 */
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
