package emaki.jiuwu.craft.chat.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.chat.ChatService;
import emaki.jiuwu.craft.chat.audit.AuditQueryService;
import emaki.jiuwu.craft.chat.audit.AuditService;
import emaki.jiuwu.craft.chat.channel.ChannelRegistry;
import emaki.jiuwu.craft.chat.config.AppConfig.ChannelDefinition;
import emaki.jiuwu.craft.chat.config.DurationParser;
import emaki.jiuwu.craft.chat.filter.FilterEntry;
import emaki.jiuwu.craft.chat.filter.FilterService;
import emaki.jiuwu.craft.chat.msg.MsgService;
import emaki.jiuwu.craft.chat.mute.MuteRecord;
import emaki.jiuwu.craft.chat.mute.MuteService;
import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.corelib.service.MessageService;

/**
 * /emakichat 子命令分发：channel list|switch|send|toggle|create|delete|set、
 * mute|unmute|mute list、filter list|add|remove|reload、reload、状态摘要。
 */
public final class ChatCommandRouter {

    private static final int MUTE_LIST_PAGE = 8;
    private static final int FILTER_LIST_PAGE = 8;

    private final ChatService chatService;
    private final ChannelRegistry registry;
    private final MuteService muteService;
    private final FilterService filterService;
    private final MsgService msgService;
    private final AuditService audit;
    private final AuditQueryService auditQueryService;
    private final MessageService messages;
    private final Runnable reload;
    private final String version;
    private final org.bukkit.plugin.Plugin owner;
    private emaki.jiuwu.craft.chat.apiimpl.ChatApiService apiService;

    public ChatCommandRouter(ChatService chatService, ChannelRegistry registry,
            MuteService muteService, FilterService filterService, MsgService msgService,
            AuditService audit, AuditQueryService auditQueryService,
            MessageService messages, Runnable reload, String version, org.bukkit.plugin.Plugin owner) {
        this.chatService = chatService;
        this.registry = registry;
        this.muteService = muteService;
        this.filterService = filterService;
        this.msgService = msgService;
        this.audit = audit;
        this.auditQueryService = auditQueryService;
        this.messages = messages;
        this.reload = reload;
        this.version = version;
        this.owner = owner;
    }

    /** 接入 API 事件派发 (可空; 用于频道启停状态事件)。 */
    public void attachApiService(emaki.jiuwu.craft.chat.apiimpl.ChatApiService apiService) {
        this.apiService = apiService;
    }

    public void route(CommandSender sender, String[] args) {
        if (args.length == 0) {
            messages.send(sender, LogTag.COMMAND, "command.status", Map.of("version", version,
                    "channels", String.valueOf(registry.snapshot().size())));
            return;
        }
        switch (args[0].toLowerCase()) {
            case "channel" -> routeChannel(sender, args);
            case "mute" -> routeMute(sender, args);
            case "unmute" -> routeUnmute(sender, args);
            case "filter" -> routeFilter(sender, args);
            case "msg" -> routeMsg(sender, args);
            case "audit" -> routeAudit(sender, args);
            case "socialspy" -> {
                if (!sender.hasPermission("emakichat.mod.spy")) {
                    deny(sender);
                    return;
                }
                Player player = requirePlayer(sender);
                if (player == null) return;
                msgService.toggleSpy(player);
            }
            case "reload" -> {
                if (sender.hasPermission("emakichat.admin.reload")) {
                    reload.run();
                    messages.send(sender, LogTag.RELOAD, "command.reloaded", Map.of());
                } else {
                    deny(sender);
                }
            }
            case "debug" -> routeDebug(sender, args);
            default -> messages.send(sender, LogTag.COMMAND, "command.unknown", Map.of("command", args[0]));
        }
    }

    private void routeChannel(CommandSender sender, String[] args) {
        if (args.length < 2) {
            messages.send(sender, LogTag.COMMAND, "command.usage", Map.of("usage", "channel <list|switch|send|toggle|create|delete|set>"));
            return;
        }
        String action = args[1].toLowerCase();
        switch (action) {
            case "list" -> {
                if (!sender.hasPermission("emakichat.chat.list")) { deny(sender); return; }
                List<String> lines = new ArrayList<>();
                for (ChannelDefinition channel : chatService.listVisible(player(sender))) {
                    lines.add(channel.id());
                }
                messages.send(sender, LogTag.COMMAND, "command.channel_list", Map.of("channels", String.join(", ", lines)));
            }
            case "switch" -> {
                if (args.length < 3) { usage(sender, "channel switch <channel>"); return; }
                Player player = requirePlayer(sender);
                if (player == null) return;
                if (!canUseChannel(player, args[2])) { deny(player); return; }
                chatService.switchChannel(player, args[2]);
            }
            case "send" -> {
                if (args.length < 4) { usage(sender, "channel send <channel> <message>"); return; }
                Player player = requirePlayer(sender);
                if (player == null) return;
                if (!canUseChannel(player, args[2])) { deny(player); return; }
                chatService.sendOnce(player, args[2], join(args, 3));
            }
            case "toggle" -> {
                if (args.length < 3) { usage(sender, "channel toggle <channel>"); return; }
                Player player = requirePlayer(sender);
                if (player == null) return;
                if (!player.hasPermission("emakichat.chat.toggle")) { deny(player); return; }
                chatService.toggleReceive(player, args[2]);
            }
            case "create" -> {
                if (!sender.hasPermission("emakichat.admin.channel")) { deny(sender); return; }
                if (args.length < 3) { usage(sender, "channel create <id>"); return; }
                String id = args[2];
                ChannelDefinition definition = new ChannelDefinition(id, id, "global", "",
                        "<white>%player%</white>: %message%", 0, "", false, false, true);
                registry.create(definition).ifPresentOrElse(
                        error -> messages.send(sender, LogTag.COMMAND, "command.channel_error", Map.of("error", error)),
                        () -> {
                            messages.send(sender, LogTag.COMMAND, "command.channel_created", Map.of("channel", id));
                            audit.logL1("channel.create", actor(sender), id, "新建频道");
                        });
            }
            case "delete" -> {
                if (!sender.hasPermission("emakichat.admin.channel")) { deny(sender); return; }
                if (args.length < 3) { usage(sender, "channel delete <id>"); return; }
                registry.delete(args[2]).ifPresentOrElse(
                        error -> messages.send(sender, LogTag.COMMAND, "command.channel_error", Map.of("error", error)),
                        () -> {
                            messages.send(sender, LogTag.COMMAND, "command.channel_deleted", Map.of("channel", args[2]));
                            audit.logL1("channel.delete", actor(sender), args[2], "删除频道");
                        });
            }
            case "set" -> {
                if (!sender.hasPermission("emakichat.admin.channel")) { deny(sender); return; }
                if (args.length < 5) { usage(sender, "channel set <id> <field> <value>"); return; }
                registry.setField(args[2], args[3], args[4]).ifPresentOrElse(
                        error -> messages.send(sender, LogTag.COMMAND, "command.channel_error", Map.of("error", error)),
                        () -> {
                            messages.send(sender, LogTag.COMMAND, "command.channel_set", Map.of("channel", args[2], "field", args[3]));
                            audit.logL1("channel.set", actor(sender), args[2], args[3] + " -> " + args[4]);
                            // API 事件: 启停字段变更派发会话状态事件
                            if (apiService != null && "enabled".equalsIgnoreCase(args[3])) {
                                apiService.fireSessionState(args[2], Boolean.parseBoolean(args[4]));
                            }
                        });
            }
            default -> messages.send(sender, LogTag.COMMAND, "command.unknown", Map.of("command", action));
        }
    }

    // ---- audit query ----

    private void routeAudit(CommandSender sender, String[] args) {
        if (!sender.hasPermission("emakichat.admin.audit")) {
            deny(sender);
            return;
        }
        if (args.length < 3 || !args[1].equalsIgnoreCase("query")) {
            usage(sender, "audit query <player> [from yyyy-MM-dd] [to yyyy-MM-dd]");
            return;
        }
        if (auditQueryService == null) {
            messages.send(sender, LogTag.COMMAND, "command.audit_unavailable", Map.of());
            return;
        }
        UUID target = resolvePlayerUuid(args[2]);
        if (target == null) {
            messages.send(sender, LogTag.COMMAND, "command.mute_error", Map.of("error", "玩家不存在或无记录: " + args[2]));
            return;
        }
        long from = args.length >= 4 ? parseDate(args[3], 0L) : 0L;
        long to = args.length >= 5 ? parseDate(args[4], Long.MAX_VALUE) : Long.MAX_VALUE;
        if (from < 0 || to < 0) {
            messages.send(sender, LogTag.COMMAND, "command.mute_error",
                    Map.of("error", "非法日期, 格式 yyyy-MM-dd"));
            return;
        }
        List<AuditQueryService.AuditRow> rows = auditQueryService.query(target.toString(), from, to, 10);
        if (rows.isEmpty()) {
            messages.send(sender, LogTag.COMMAND, "command.audit_empty", Map.of("player", args[2]));
            return;
        }
        messages.send(sender, LogTag.COMMAND, "command.audit_header",
                Map.of("player", args[2], "count", String.valueOf(rows.size())));
        for (AuditQueryService.AuditRow row : rows) {
            messages.send(sender, LogTag.COMMAND, "command.audit_entry", Map.of(
                    "layer", row.layer(),
                    "time", formatTime(row.occurredAt()),
                    "type", row.type(),
                    "actor", row.actor(),
                    "target", row.target()));
        }
    }

    private static long parseDate(String text, long fallback) {
        if (text == null || text.isBlank()) {
            return fallback;
        }
        try {
            return java.time.LocalDate.parse(text.trim())
                    .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (java.time.format.DateTimeParseException exception) {
            return -1;
        }
    }

    // ---- msg ----

    private void routeMsg(CommandSender sender, String[] args) {
        if (args.length < 2) {
            usage(sender, "msg <ignore <player>|toggle>");
            return;
        }
        switch (args[1].toLowerCase()) {
            case "ignore" -> {
                if (!sender.hasPermission("emakichat.msg.ignore")) { deny(sender); return; }
                if (args.length < 3) { usage(sender, "msg ignore <player>"); return; }
                msgService.toggleIgnore(sender, args[2]);
            }
            case "toggle" -> {
                if (!sender.hasPermission("emakichat.msg.receive")) { deny(sender); return; }
                msgService.toggleReceive(sender);
            }
            default -> messages.send(sender, LogTag.COMMAND, "command.unknown", Map.of("command", args[1]));
        }
    }

    // ---- mute / unmute ----

    private void routeMute(CommandSender sender, String[] args) {
        if (args.length < 2) {
            usage(sender, "mute <player> [duration] [scope] [reason] | mute list [player] [scope]");
            return;
        }
        if (args[1].equalsIgnoreCase("list")) {
            routeMuteList(sender, args);
            return;
        }
        if (!sender.hasPermission("emakichat.mod.mute")) {
            deny(sender);
            return;
        }
        String playerName = args[1];
        UUID target = resolvePlayerUuid(playerName);
        if (target == null) {
            messages.send(sender, LogTag.COMMAND, "command.mute_error", Map.of("error", "玩家不存在或无记录: " + playerName));
            return;
        }
        long durationSeconds = 0;
        if (args.length >= 3) {
            Long parsed = DurationParser.parseSeconds(args[2]).orElse(null);
            if (parsed == null) {
                messages.send(sender, LogTag.COMMAND, "command.mute_error",
                        Map.of("error", "非法时长: " + args[2] + " (示例: 10m / 2h / 1d / perm)"));
                return;
            }
            durationSeconds = parsed;
        }
        String scopeKey = "global";
        if (args.length >= 4) {
            String resolved = resolveScopeKey(args[3]);
            if (resolved == null) {
                messages.send(sender, LogTag.COMMAND, "command.mute_error",
                        Map.of("error", "非法范围: " + args[3] + " (global 或频道 id)"));
                return;
            }
            scopeKey = resolved;
        }
        String reason = args.length >= 5 ? join(args, 4) : "";
        final String finalScopeKey = scopeKey;
        final long finalDuration = durationSeconds;
        final String finalReason = reason;
        String scopeType = scopeKey.startsWith("channel:") ? "channel" : "global";
        String scopeChannel = scopeKey.startsWith("channel:") ? scopeKey.substring("channel:".length()) : "";
        muteService.mute(target, playerName, scopeType, scopeChannel, finalDuration, finalReason,
                sender instanceof Player player ? player.getUniqueId() : null, sender.getName())
                .ifPresentOrElse(
                        error -> messages.send(sender, LogTag.COMMAND, "command.mute_error", Map.of("error", error)),
                        () -> messages.send(sender, LogTag.COMMAND, "command.mute_applied", Map.of(
                                "player", playerName,
                                "scope", finalScopeKey,
                                "duration", finalDuration <= 0 ? "perm" : DurationParser.format(finalDuration),
                                "reason", finalReason.isBlank() ? "-" : finalReason)));
    }

    private void routeUnmute(CommandSender sender, String[] args) {
        if (!sender.hasPermission("emakichat.mod.mute")) {
            deny(sender);
            return;
        }
        if (args.length < 2) {
            usage(sender, "unmute <player> [scope]");
            return;
        }
        String playerName = args[1];
        UUID target = resolvePlayerUuid(playerName);
        if (target == null) {
            messages.send(sender, LogTag.COMMAND, "command.mute_error", Map.of("error", "玩家不存在或无记录: " + playerName));
            return;
        }
        String scopeKey = null;
        if (args.length >= 3) {
            scopeKey = resolveScopeKey(args[2]);
            if (scopeKey == null) {
                messages.send(sender, LogTag.COMMAND, "command.mute_error",
                        Map.of("error", "非法范围: " + args[2] + " (global 或频道 id)"));
                return;
            }
        }
        final String finalScopeKey = scopeKey;
        muteService.unmute(target, playerName, finalScopeKey,
                sender instanceof Player player ? player.getUniqueId() : null, sender.getName())
                .ifPresentOrElse(
                        error -> messages.send(sender, LogTag.COMMAND, "command.mute_error", Map.of("error", error)),
                        () -> messages.send(sender, LogTag.COMMAND, "command.mute_removed", Map.of(
                                "player", playerName,
                                "scope", finalScopeKey == null ? "全部" : finalScopeKey)));
    }

    private void routeMuteList(CommandSender sender, String[] args) {
        if (!sender.hasPermission("emakichat.mod.mute.list")) {
            deny(sender);
            return;
        }
        UUID target = args.length >= 3 ? resolvePlayerUuid(args[2]) : null;
        if (args.length >= 3 && target == null) {
            messages.send(sender, LogTag.COMMAND, "command.mute_error", Map.of("error", "玩家不存在或无记录: " + args[2]));
            return;
        }
        String scopeType = null;
        if (args.length >= 4) {
            String scopeKey = resolveScopeKey(args[3]);
            if (scopeKey == null) {
                messages.send(sender, LogTag.COMMAND, "command.mute_error",
                        Map.of("error", "非法范围: " + args[3]));
                return;
            }
            scopeType = scopeKey.startsWith("channel:") ? "channel" : "global";
        }
        List<MuteRecord> records = muteService.query(target, scopeType);
        if (records.isEmpty()) {
            messages.send(sender, LogTag.COMMAND, "command.mute_none",
                    Map.of("player", args.length >= 3 ? args[2] : "全部"));
            return;
        }
        messages.send(sender, LogTag.COMMAND, "command.mute_list_header", Map.of("count", String.valueOf(records.size())));
        long now = System.currentTimeMillis();
        for (MuteRecord record : records) {
            messages.send(sender, LogTag.COMMAND, "command.mute_list_entry", Map.of(
                    "player", record.playerName(),
                    "scope", record.scopeKey(),
                    "duration", record.permanent() ? "永久" : "至 " + formatTime(record.expiresAt()),
                    "reason", record.reason().isBlank() ? "-" : record.reason(),
                    "issuer", record.issuedByName(),
                    "time", formatTime(record.issuedAt())));
        }
    }

    // ---- filter ----

    private void routeFilter(CommandSender sender, String[] args) {
        if (!sender.hasPermission("emakichat.admin.filter")) {
            deny(sender);
            return;
        }
        if (args.length < 2) {
            usage(sender, "filter <list [page]|add <term> <action> [severity]|remove <term>|reload>");
            return;
        }
        switch (args[1].toLowerCase()) {
            case "list" -> routeFilterList(sender, args);
            case "add" -> {
                if (args.length < 4) { usage(sender, "filter add <term> <action> [severity]"); return; }
                String action = args[3].toLowerCase();
                if (!FilterEntry.ACTIONS.contains(action)) {
                    messages.send(sender, LogTag.COMMAND, "command.mute_error",
                            Map.of("error", "非法处置动作: " + args[3] + " (log/warn/block/mute)"));
                    return;
                }
                String severity = args.length >= 5 ? args[4].toLowerCase() : "mid";
                if (!FilterEntry.SEVERITIES.contains(severity)) {
                    messages.send(sender, LogTag.COMMAND, "command.mute_error",
                            Map.of("error", "非法处置级别: " + args[4] + " (low/mid/high)"));
                    return;
                }
                FilterEntry entry = new FilterEntry(args[2], args[2], action, severity,
                        java.util.Set.of("global"), false);
                filterService.add(entry).ifPresentOrElse(
                        error -> messages.send(sender, LogTag.COMMAND, "command.mute_error", Map.of("error", error)),
                        () -> {
                            messages.send(sender, LogTag.COMMAND, "command.filter_added", Map.of(
                                    "term", args[2], "action", action, "severity", severity));
                            audit.logL1("filter.add", actor(sender), args[2], action + " | " + severity);
                        });
            }
            case "remove" -> {
                if (args.length < 3) { usage(sender, "filter remove <term>"); return; }
                java.util.Optional<String> error = filterService.remove(args[2]);
                if (error.isPresent()) {
                    if (error.get().startsWith("词条不存在")) {
                        messages.send(sender, LogTag.COMMAND, "command.filter_missing", Map.of("term", args[2]));
                    } else {
                        messages.send(sender, LogTag.COMMAND, "command.mute_error", Map.of("error", error.get()));
                    }
                    return;
                }
                messages.send(sender, LogTag.COMMAND, "command.filter_removed", Map.of("term", args[2]));
                audit.logL1("filter.remove", actor(sender), args[2], "删除词条");
            }
            case "reload" -> {
                // 词表加载不阻塞主线程 —— 10 万条解析在异步线程执行 (快照写时替换,
                // 期间聊天仍用旧快照判定, 不丢消息), 完成后异步回执 (Adventure 发送线程安全)
                emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi.scheduling().runAsync(owner, () -> {
                    filterService.reload();
                    messages.send(sender, LogTag.COMMAND, "command.filter_reloaded",
                            Map.of("count", String.valueOf(filterService.termCount())));
                    audit.logL1("filter.reload", actor(sender), "-", "词表重载 " + filterService.termCount() + " 条");
                });
            }
            default -> messages.send(sender, LogTag.COMMAND, "command.unknown", Map.of("command", args[1]));
        }
    }

    private void routeFilterList(CommandSender sender, String[] args) {
        List<FilterEntry> entries = filterService.listEntries();
        if (entries.isEmpty()) {
            messages.send(sender, LogTag.COMMAND, "command.filter_empty", Map.of());
            return;
        }
        int page = 1;
        if (args.length >= 3) {
            try {
                page = Math.max(1, Integer.parseInt(args[2]));
            } catch (NumberFormatException ignored) {
                page = 1;
            }
        }
        int pages = (entries.size() + FILTER_LIST_PAGE - 1) / FILTER_LIST_PAGE;
        page = Math.min(page, pages);
        messages.send(sender, LogTag.COMMAND, "command.filter_list_header",
                Map.of("page", page + "/" + pages, "total", String.valueOf(entries.size())));
        int from = (page - 1) * FILTER_LIST_PAGE;
        int to = Math.min(from + FILTER_LIST_PAGE, entries.size());
        for (FilterEntry entry : entries.subList(from, to)) {
            messages.send(sender, LogTag.COMMAND, "command.filter_list_entry", Map.of(
                    "term", entry.term(),
                    "action", entry.action(),
                    "severity", entry.severity(),
                    "scopes", String.join(", ", entry.scopes())));
        }
    }

    // ---- 辅助 ----

    /**
     * 频道命令权限: 频道未配置 permission 时人人可用; 配置了则须持频道权限或
     * {@code emakichat.chat.<channel>} 节点。频道不存在时放行,
     * 由后续调用给出「频道不可用」的准确提示。
     */
    private boolean canUseChannel(Player player, String channelId) {
        if (player.hasPermission("emakichat.admin.channel")) {
            return true;
        }
        ChannelDefinition channel = registry.byId(channelId).orElse(null);
        if (channel == null) {
            return true;
        }
        String required = channel.permission();
        if (required == null || required.isBlank()) {
            return true;
        }
        return player.hasPermission(required) || player.hasPermission("emakichat.chat." + channelId);
    }

    private static String actor(CommandSender sender) {
        return sender instanceof Player player ? player.getUniqueId().toString() : "console";
    }

    private UUID resolvePlayerUuid(String name) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getName().equalsIgnoreCase(name)) {
                return player.getUniqueId();
            }
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayerIfCached(name);
        return offline == null ? null : offline.getUniqueId();
    }

    /** 解析范围参数: {@code global} 或频道 id (须存在); 非法返回 {@code null}。 */
    private String resolveScopeKey(String arg) {
        if (arg == null || arg.isBlank()) {
            return null;
        }
        String value = arg.trim();
        if (value.equalsIgnoreCase("global")) {
            return "global";
        }
        String channelId = value.startsWith("channel:") ? value.substring("channel:".length()) : value;
        return registry.byId(channelId).isPresent() ? "channel:" + channelId : null;
    }

    private static String formatTime(long epochMillis) {
        return java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
                .withZone(java.time.ZoneId.systemDefault())
                .format(java.time.Instant.ofEpochMilli(epochMillis));
    }

    public List<String> suggest(CommandSender sender, String[] args) {
        if (args.length <= 1) {
            return filter(List.of("channel", "mute", "unmute", "filter", "msg", "audit", "socialspy", "reload"),
                    args.length == 0 ? "" : args[0]);
        }
        if (args[0].equalsIgnoreCase("audit") && args.length == 2) {
            return filter(List.of("query"), args[1]);
        }
        if (args[0].equalsIgnoreCase("channel") && args.length == 2) {
            return filter(List.of("list", "switch", "send", "toggle", "create", "delete", "set"), args[1]);
        }
        if (args[0].equalsIgnoreCase("mute") && args.length == 2) {
            return filter(List.of("list"), args[1]);
        }
        if (args[0].equalsIgnoreCase("filter") && args.length == 2) {
            return filter(List.of("list", "add", "remove", "reload"), args[1]);
        }
        if (args[0].equalsIgnoreCase("msg") && args.length == 2) {
            return filter(List.of("ignore", "toggle"), args[1]);
        }
        return List.of();
    }

    private static List<String> filter(List<String> options, String prefix) {
        String lower = prefix.toLowerCase();
        List<String> result = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase().startsWith(lower)) {
                result.add(option);
            }
        }
        return result;
    }

    private static String join(String[] args, int from) {
        return String.join(" ", java.util.Arrays.copyOfRange(args, from, args.length));
    }

    private Player player(CommandSender sender) {
        return sender instanceof Player player ? player : null;
    }

    private Player requirePlayer(CommandSender sender) {
        Player player = player(sender);
        if (player == null) {
            messages.send(sender, LogTag.COMMAND, "command.player_only", Map.of());
        }
        return player;
    }

    private void usage(CommandSender sender, String usage) {
        messages.send(sender, LogTag.COMMAND, "command.usage", Map.of("usage", usage));
    }

    private void deny(CommandSender sender) {
        // SEC-02/SEC-05: 越权拒绝须计数入审计 (L1 管理动作层)
        audit.logL1("permission.denied", actor(sender), sender.getName(), "权限不足, 操作被拒绝");
        messages.send(sender, LogTag.COMMAND, "command.no_permission", Map.of());
    }

    // ---- debug ----

    /** 诊断输出: audit=断盘缓冲计数, filter=词表规模, channel=频道规模。 */
    private void routeDebug(CommandSender sender, String[] args) {
        if (!sender.hasPermission("emakichat.admin.debug")) {
            deny(sender);
            return;
        }
        if (args.length < 2) {
            usage(sender, "debug <audit|filter|channel>");
            return;
        }
        switch (args[1].toLowerCase()) {
            case "audit" -> messages.send(sender, LogTag.COMMAND, "command.debug_line", Map.of(
                    "module", "audit",
                    "detail", "pending=" + audit.pendingCount() + ", dropped=" + audit.droppedCount()));
            case "filter" -> messages.send(sender, LogTag.COMMAND, "command.debug_line", Map.of(
                    "module", "filter",
                    "detail", "terms=" + filterService.termCount()));
            case "channel" -> messages.send(sender, LogTag.COMMAND, "command.debug_line", Map.of(
                    "module", "channel",
                    "detail", "count=" + registry.snapshot().size() + ", default=" + defaultChannelId()));
            default -> usage(sender, "debug <audit|filter|channel>");
        }
    }

    private String defaultChannelId() {
        for (ChannelDefinition channel : registry.snapshot().values()) {
            if (channel.isDefault()) {
                return channel.id();
            }
        }
        return "global";
    }
}
