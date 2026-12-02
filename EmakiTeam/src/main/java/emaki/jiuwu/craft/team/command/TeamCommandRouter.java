package emaki.jiuwu.craft.team.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.team.api.Result;
import emaki.jiuwu.craft.team.api.TeamJoinMode;
import emaki.jiuwu.craft.team.api.TeamSnapshot;
import emaki.jiuwu.craft.team.config.AppConfig;
import emaki.jiuwu.craft.team.service.RenameInputService;
import emaki.jiuwu.craft.team.service.TeamChatService;
import emaki.jiuwu.craft.team.service.TeamService;
import emaki.jiuwu.craft.team.service.TeleportService;
import emaki.jiuwu.craft.team.storage.StoreConverter;

public final class TeamCommandRouter {

    private static final List<String> ROOT_SUBCOMMANDS = List.of(
            "help", "create", "invite", "invite-permission", "accept", "deny", "join", "apply",
            "leave", "kick", "transfer", "disband", "chat", "info", "settings", "role", "tp", "tphere",
            "tp-permission", "tpaccept", "tpdeny", "reload", "admin");

    private static final int AUDIT_PAGE_SIZE = 8;
    private static final java.time.format.DateTimeFormatter AUDIT_TIME_FORMAT =
            java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
                    .withZone(java.time.ZoneId.systemDefault());

    private final TeamService teams;
    private final TeleportService teleports;
    private final TeamChatService chat;
    private final MessageService messages;
    private final Supplier<AppConfig> config;
    private final Runnable reloadAction;
    private final BiFunction<String, String, StoreConverter.Report> convertAction;
    private final java.util.function.Function<Boolean, Result<emaki.jiuwu.craft.team.service.DungeonMigrateService.Report>> migrateAction;
    private final RenameInputService renameInputs;
    private emaki.jiuwu.craft.team.gui.TeamGuiService gui;

    public TeamCommandRouter(TeamService teams, TeleportService teleports, TeamChatService chat,
            MessageService messages, Supplier<AppConfig> config, Runnable reloadAction,
            BiFunction<String, String, StoreConverter.Report> convertAction,
            java.util.function.Function<Boolean, Result<emaki.jiuwu.craft.team.service.DungeonMigrateService.Report>> migrateAction,
            RenameInputService renameInputs) {
        this.teams = teams;
        this.teleports = teleports;
        this.chat = chat;
        this.messages = messages;
        this.config = config;
        this.reloadAction = reloadAction;
        this.convertAction = convertAction;
        this.migrateAction = migrateAction;
        this.renameInputs = renameInputs;
    }

    public void attachGui(emaki.jiuwu.craft.team.gui.TeamGuiService gui) {
        this.gui = gui;
    }

    public void route(CommandSender sender, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "" -> {
                if (gui != null && sender instanceof Player player) {
                    gui.openMain(player);
                } else {
                    sendInfo(sender, sender instanceof Player player ? player.getUniqueId() : null);
                }
            }
            case "help" -> sendHelp(sender);
            case "create" -> create(sender, args);
            case "invite" -> invite(sender, args);
            case "invite-permission" -> invitePermission(sender, args);
            case "accept" -> accept(sender, args);
            case "deny" -> deny(sender, args);
            case "join" -> join(sender, args);
            case "apply" -> apply(sender, args);
            case "leave" -> leave(sender, args);
            case "kick" -> kick(sender, args);
            case "transfer" -> transfer(sender, args);
            case "disband" -> disband(sender, args);
            case "chat" -> chat(sender);
            case "info" -> info(sender, args);
            case "settings" -> settings(sender, args);
            case "role" -> role(sender, args);
            case "tp" -> tp(sender, args);
            case "tphere" -> tphere(sender);
            case "tp-permission" -> tpPermission(sender, args);
            case "tpaccept" -> tpaccept(sender, args);
            case "tpdeny" -> tpdeny(sender, args);
            case "reload" -> reload(sender);
            case "admin" -> admin(sender, args);
            default -> messages.send(sender, "command.unknown", Map.of("command", sub));
        }
    }

    private void create(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender, "emakiteam.create");
        if (player == null) {
            return;
        }
        if (args.length < 2) {
            usage(sender, "create <name>");
            return;
        }
        sendResult(sender, teams.createTeam(player.getUniqueId(), args[1]));
    }

    private void invite(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender, "emakiteam.invite");
        if (player == null) {
            return;
        }
        if (args.length < 2) {
            usage(sender, "invite <player>");
            return;
        }
        UUID target = resolvePlayer(sender, args[1]);
        if (target == null) {
            return;
        }
        sendResult(sender, teams.invite(player.getUniqueId(), target));
    }

    private void invitePermission(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender, "emakiteam.invite.permission");
        if (player == null) {
            return;
        }
        Boolean all = parseDelegation(sender, args);
        if (all == null) {
            return;
        }
        sendResult(sender, teams.setInvitePermission(player.getUniqueId(), all));
    }

    private void tpPermission(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender, "emakiteam.tp.permission");
        if (player == null) {
            return;
        }
        if (!config.get().tpahere().enabled()) {
            messages.send(sender, "errors.teleport_disabled", Map.of());
            return;
        }
        Boolean all = parseDelegation(sender, args);
        if (all == null) {
            return;
        }
        sendResult(sender, teams.setTeleportPermission(player.getUniqueId(), all));
    }

    private Boolean parseDelegation(CommandSender sender, String[] args) {
        if (args.length < 2) {
            usage(sender, args[0] + " <leader|all>");
            return null;
        }
        String value = args[1].toLowerCase(Locale.ROOT);
        if (value.equals("leader") || value.equals("队长")) {
            return Boolean.FALSE;
        }
        if (value.equals("all") || value.equals("全员")) {
            return Boolean.TRUE;
        }
        messages.send(sender, "command.bad_argument", Map.of("value", args[1]));
        return null;
    }

    private void accept(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender, "emakiteam.accept");
        if (player == null) {
            return;
        }
        UUID inviter = args.length >= 2 ? resolvePlayer(sender, args[1]) : null;
        if (args.length >= 2 && inviter == null) {
            return;
        }
        Result<emaki.jiuwu.craft.team.api.TeamSnapshot> accepted =
                teams.acceptInvite(player.getUniqueId(), inviter);
        if (!accepted.isSuccess()
                && emaki.jiuwu.craft.team.api.TeamErrorCodes.INVITE_NOT_FOUND.equals(accepted.code())
                && inviter != null) {
            accepted = teams.approveApply(player.getUniqueId(), inviter);
        }
        sendResult(sender, accepted);
    }

    private void deny(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender, "emakiteam.deny");
        if (player == null) {
            return;
        }
        UUID inviter = args.length >= 2 ? resolvePlayer(sender, args[1]) : null;
        if (args.length >= 2 && inviter == null) {
            return;
        }
        sendResult(sender, teams.denyInvite(player.getUniqueId(), inviter));
    }

    private void join(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender, "emakiteam.join");
        if (player == null) {
            return;
        }
        if (args.length < 2) {
            usage(sender, "join <team>");
            return;
        }
        sendResult(sender, teams.joinOpenTeam(player.getUniqueId(), args[1]));
    }

    private void apply(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender, "emakiteam.apply");
        if (player == null) {
            return;
        }
        if (args.length < 2) {
            usage(sender, "apply <team>");
            return;
        }
        sendResult(sender, teams.applyToTeam(player.getUniqueId(), args[1]));
    }

    private void leave(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender, "emakiteam.leave");
        if (player == null) {
            return;
        }
        sendResult(sender, teams.leaveTeam(player.getUniqueId()));
    }

    private void kick(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender, "emakiteam.kick");
        if (player == null) {
            return;
        }
        if (args.length < 2) {
            usage(sender, "kick <player>");
            return;
        }
        UUID target = resolvePlayer(sender, args[1]);
        if (target == null) {
            return;
        }
        sendResult(sender, teams.kick(player.getUniqueId(), target));
    }

    private void transfer(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender, "emakiteam.transfer");
        if (player == null) {
            return;
        }
        if (args.length < 2) {
            usage(sender, "transfer <player>");
            return;
        }
        UUID target = resolvePlayer(sender, args[1]);
        if (target == null) {
            return;
        }
        sendResult(sender, teams.transferLeadership(player.getUniqueId(), target));
    }

    private void disband(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender, "emakiteam.disband");
        if (player == null) {
            return;
        }
        boolean confirmed = args.length >= 2
                && (args[1].equalsIgnoreCase("confirm") || args[1].equals("确认"));
        sendResult(sender, teams.disband(player.getUniqueId(), confirmed));
    }

    private void chat(CommandSender sender) {
        Player player = requirePlayer(sender, "emakiteam.chat");
        if (player == null) {
            return;
        }
        if (teams.snapshotOf(player.getUniqueId()).isEmpty()) {
            messages.send(sender, "errors.not_in_team", Map.of());
            return;
        }
        boolean enabled = chat.toggle(player.getUniqueId());
        messages.send(sender, enabled ? "chat.toggled_on" : "chat.toggled_off", Map.of());
    }

    private void info(CommandSender sender, String[] args) {
        if (!sender.hasPermission("emakiteam.info")) {
            messages.send(sender, "command.no_permission", Map.of());
            return;
        }
        if (args.length < 2) {
            UUID teamId = sender instanceof Player player ? player.getUniqueId() : null;
            sendInfo(sender, teamId);
            return;
        }
        TeamSnapshot snapshot = teams.registry().teamByName(args[1]) == null
                ? TeamSnapshot.empty()
                : teams.snapshotById(teams.registry().teamByName(args[1]).id());
        if (snapshot.isEmpty()) {
            messages.send(sender, "errors.team_not_found", Map.of());
            return;
        }
        sendSnapshot(sender, snapshot);
    }

    private void settings(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender, "emakiteam.settings");
        if (player == null) {
            return;
        }
        if (args.length < 3) {
            if (args.length == 2 && "display_name".equalsIgnoreCase(args[1])) {
                renameInputs.capture(player.getUniqueId());
                return;
            }
            usage(sender, "settings <join_mode|invite_permission|tp_permission|chat_enabled|bonus_enabled> <value> | settings display_name [value]");
            return;
        }
        String key = args[1].toLowerCase(Locale.ROOT);
        String value = args[2].toLowerCase(Locale.ROOT);
        switch (key) {
            case "join_mode" -> {
                TeamJoinMode mode = TeamJoinMode.fromId(value);
                if (mode == null) {
                    messages.send(sender, "command.bad_argument", Map.of("value", args[2]));
                    return;
                }
                sendResult(sender, teams.setJoinMode(player.getUniqueId(), mode));
            }
            case "invite_permission" -> {
                Boolean all = parseDelegation(sender, new String[] { args[0], args[2] });
                if (all != null) {
                    sendResult(sender, teams.setInvitePermission(player.getUniqueId(), all));
                }
            }
            case "tp_permission" -> {
                Boolean all = parseDelegation(sender, new String[] { args[0], args[2] });
                if (all != null) {
                    sendResult(sender, teams.setTeleportPermission(player.getUniqueId(), all));
                }
            }
            case "chat_enabled" -> sendResult(sender, teams.setChatEnabled(player.getUniqueId(), parseOnOff(args[2])));
            case "bonus_enabled" -> sendResult(sender, teams.setBonusEnabled(player.getUniqueId(), parseOnOff(args[2])));
            case "display_name" -> sendResult(sender,
                    teams.setDisplayName(player.getUniqueId(), String.join(" ", java.util.Arrays.copyOfRange(args, 2, args.length))));
            default -> messages.send(sender, "command.bad_argument", Map.of("value", args[1]));
        }
    }

    private void tp(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender, "emakiteam.tp.tpa");
        if (player == null) {
            return;
        }
        if (!config.get().tpa().enabled()) {
            messages.send(sender, "errors.teleport_disabled", Map.of());
            return;
        }
        if (args.length < 2) {
            usage(sender, "tp <player>");
            return;
        }
        UUID target = resolvePlayer(sender, args[1]);
        if (target == null) {
            return;
        }
        sendResult(sender, teleports.requestTo(player.getUniqueId(), target));
    }

    private void tphere(CommandSender sender) {
        Player player = requirePlayer(sender, "emakiteam.tp.tpahere");
        if (player == null) {
            return;
        }
        sendResult(sender, teleports.requestHere(player.getUniqueId()));
    }

    private void tpaccept(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender, "emakiteam.tp.accept");
        if (player == null) {
            return;
        }
        UUID requester = args.length >= 2 ? resolvePlayer(sender, args[1]) : null;
        if (args.length >= 2 && requester == null) {
            return;
        }
        sendResult(sender, teleports.accept(player.getUniqueId(), requester));
    }

    private void tpdeny(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender, "emakiteam.tp.deny");
        if (player == null) {
            return;
        }
        UUID requester = args.length >= 2 ? resolvePlayer(sender, args[1]) : null;
        if (args.length >= 2 && requester == null) {
            return;
        }
        sendResult(sender, teleports.reject(player.getUniqueId(), requester));
    }

    private void role(CommandSender sender, String[] args) {
        Player player = requirePlayer(sender, "emakiteam.role.assign");
        if (player == null) {
            return;
        }
        if (args.length < 4 || !args[1].equalsIgnoreCase("set")) {
            usage(sender, "role set <player> <role>");
            return;
        }
        UUID target = resolvePlayer(sender, args[2]);
        if (target == null) {
            return;
        }
        sendResult(sender, teams.setRole(player.getUniqueId(), target, args[3]));
    }

    private boolean parseOnOff(String value) {
        String normalized = value.toLowerCase(Locale.ROOT);
        return normalized.equals("on") || normalized.equals("true") || normalized.equals("yes")
                || normalized.equals("\u5f00");
    }

    private void reload(CommandSender sender) {
        if (!sender.hasPermission("emakiteam.reload")) {
            messages.send(sender, "command.no_permission", Map.of());
            return;
        }
        reloadAction.run();
    }

    private void admin(CommandSender sender, String[] args) {
        if (args.length < 2) {
            usage(sender, "admin <disband|audit|convert> ...");
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "disband" -> {
                if (!sender.hasPermission("emakiteam.admin.disband")) {
                    messages.send(sender, "command.no_permission", Map.of());
                    return;
                }
                if (args.length < 3) {
                    usage(sender, "admin disband <team>");
                    return;
                }
                sendResult(sender, teams.adminDisband(
                        sender instanceof Player player ? player.getUniqueId() : null, args[2]));
            }
            case "audit" -> audit(sender, args);
            case "migrate" -> {
                if (!sender.hasPermission("emakiteam.admin.migrate")) {
                    messages.send(sender, "command.no_permission", Map.of());
                    return;
                }
                if (args.length < 3 || !args[2].equalsIgnoreCase("dungeon")) {
                    usage(sender, "admin migrate dungeon [dry-run]");
                    return;
                }
                boolean dryRun = args.length >= 4 && args[3].equalsIgnoreCase("dry-run");
                Result<emaki.jiuwu.craft.team.service.DungeonMigrateService.Report> result = migrateAction.apply(dryRun);
                if (result.isSuccess()) {
                    var report = result.value();
                    messages.send(sender, dryRun ? "console.migrate_dry_run" : "console.migrate_done",
                            Map.of("migrated", report.migrated(), "skipped", report.skipped(),
                                    "conflicts", report.conflicts(), "warnings", report.warnings(),
                                    "notMigrated", report.notMigrated()));
                } else {
                    sendResult(sender, result);
                }
            }
            case "convert" -> {
                if (!sender.hasPermission("emakiteam.admin.convert")) {
                    messages.send(sender, "command.no_permission", Map.of());
                    return;
                }
                if (args.length < 4) {
                    usage(sender, "admin convert <file|database> <database|file>");
                    return;
                }
                StoreConverter.Report report = convertAction.apply(args[2].toLowerCase(Locale.ROOT),
                        args[3].toLowerCase(Locale.ROOT));
                if (report == null) {
                    messages.send(sender, "command.bad_argument", Map.of("value", args[2] + " " + args[3]));
                    return;
                }
                messages.send(sender, report.success() ? "console.convert_done" : "console.convert_failed",
                        Map.of("teams", report.teams(), "invites", report.invites(), "detail", report.detail()));
            }
            default -> messages.send(sender, "command.unknown", Map.of("command", args[1]));
        }
    }

    private void audit(CommandSender sender, String[] args) {
        if (!sender.hasPermission("emakiteam.audit")) {
            messages.send(sender, "command.no_permission", Map.of());
            return;
        }
        if (args.length < 3) {
            usage(sender, "admin audit <team> [player] [page]");
            return;
        }
        emaki.jiuwu.craft.team.domain.TeamRecord team = teams.registry().teamByName(args[2]);
        if (team == null) {
            messages.send(sender, "errors.team_not_found", Map.of());
            return;
        }
        String playerFilter = null;
        int page = 1;
        for (int index = 3; index < args.length; index++) {
            if (args[index].matches("\\d+")) {
                page = Integer.parseInt(args[index]);
            } else {
                playerFilter = args[index];
            }
        }
        emaki.jiuwu.craft.team.audit.AuditService.Page result =
                teams.auditService().query(team.id(), playerFilter, page - 1, AUDIT_PAGE_SIZE);
        if (result.count() == 0) {
            messages.send(sender, "command.audit_empty", Map.of("team", team.name()));
            return;
        }
        messages.send(sender, "command.audit_header", Map.of("team", team.name(),
                "page", result.page() + 1, "pages", result.totalPages(), "count", result.count()));
        for (emaki.jiuwu.craft.team.audit.AuditRecord record : result.records()) {
            String target = record.target();
            if (!record.detail().isEmpty()) {
                target = target.isEmpty() ? record.detail() : target + "/" + record.detail();
            }
            messages.send(sender, "command.audit_line", Map.of(
                    "time", AUDIT_TIME_FORMAT.format(java.time.Instant.ofEpochMilli(record.time())),
                    "operator", record.operatorName().isEmpty() ? "-" : record.operatorName(),
                    "action", record.action(),
                    "target", target.isEmpty() ? "-" : target,
                    "result", record.result()));
        }
    }

    private void sendInfo(CommandSender sender, UUID playerId) {
        if (playerId == null) {
            messages.send(sender, "command.player_only", Map.of());
            return;
        }
        TeamSnapshot snapshot = teams.snapshotOf(playerId);
        if (snapshot.isEmpty()) {
            messages.send(sender, "errors.not_in_team", Map.of());
            return;
        }
        sendSnapshot(sender, snapshot);
    }

    private void sendSnapshot(CommandSender sender, TeamSnapshot snapshot) {
        messages.send(sender, "team.info", Map.of(
                "team", snapshot.name(),
                "leader", nameOf(snapshot.leaderId()),
                "members", snapshot.members().size(),
                "max", snapshot.maxMembers() == 0 ? "\u221e" : snapshot.maxMembers(),
                "mode", snapshot.joinMode().id()));
    }

    private void sendHelp(CommandSender sender) {
        messages.send(sender, "command.help_header", Map.of());
        for (String sub : ROOT_SUBCOMMANDS) {
            String permission = permissionOf(sub);
            if (permission == null || sender.hasPermission(permission)) {
                messages.send(sender, "command.help_line", Map.of("command", sub));
            }
        }
    }

    private String permissionOf(String sub) {
        return switch (sub) {
            case "help" -> "emakiteam.use";
            case "create" -> "emakiteam.create";
            case "invite" -> "emakiteam.invite";
            case "invite-permission" -> "emakiteam.invite.permission";
            case "accept" -> "emakiteam.accept";
            case "deny" -> "emakiteam.deny";
            case "join" -> "emakiteam.join";
            case "apply" -> "emakiteam.apply";
            case "leave" -> "emakiteam.leave";
            case "kick" -> "emakiteam.kick";
            case "transfer" -> "emakiteam.transfer";
            case "disband" -> "emakiteam.disband";
            case "chat" -> "emakiteam.chat";
            case "info" -> "emakiteam.info";
            case "settings" -> "emakiteam.settings";
            case "tp" -> "emakiteam.tp.tpa";
            case "tphere" -> "emakiteam.tp.tpahere";
            case "tp-permission" -> "emakiteam.tp.permission";
            case "tpaccept" -> "emakiteam.tp.accept";
            case "tpdeny" -> "emakiteam.tp.deny";
            case "reload" -> "emakiteam.reload";
            case "admin" -> "emakiteam.admin.disband";
            default -> null;
        };
    }

    private Player requirePlayer(CommandSender sender, String permission) {
        if (!(sender instanceof Player player)) {
            messages.send(sender, "command.player_only", Map.of());
            return null;
        }
        if (!sender.hasPermission(permission)) {
            messages.send(sender, "command.no_permission", Map.of());
            return null;
        }
        return player;
    }

    private UUID resolvePlayer(CommandSender sender, String name) {
        Player target = Bukkit.getPlayerExact(name);
        if (target == null) {
            messages.send(sender, "errors.target_not_found", Map.of("player", name));
            return null;
        }
        return target.getUniqueId();
    }

    private void usage(CommandSender sender, String usage) {
        messages.send(sender, "command.usage", Map.of("usage", usage));
    }

    private String nameOf(UUID playerId) {
        Player player = Bukkit.getPlayer(playerId);
        return player == null ? String.valueOf(playerId) : player.getName();
    }

    private <T> void sendResult(CommandSender sender, Result<T> result) {
        if (!result.isSuccess()) {
            messages.send(sender, result.messageKey(), result.args());
        }
    }

    public List<String> suggest(CommandSender sender, String[] args) {
        if (args.length <= 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> candidates = new ArrayList<>();
            for (String sub : ROOT_SUBCOMMANDS) {
                String permission = permissionOf(sub);
                if (!sub.startsWith(prefix)) {
                    continue;
                }
                if (permission == null || sender.hasPermission(permission)) {
                    candidates.add(sub);
                }
            }
            return candidates;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            return switch (sub) {
                case "invite", "accept", "deny", "kick", "transfer", "tp", "tpaccept", "tpdeny" -> onlineNames(args[1]);
                case "invite-permission", "tp-permission" -> filter(List.of("leader", "all"), args[1]);
                case "settings" -> filter(List.of("join_mode", "invite_permission", "tp_permission",
                        "chat_enabled", "bonus_enabled", "display_name"), args[1]);
                case "join", "apply", "info" -> filter(teamNames(), args[1]);
                case "role" -> filter(List.of("set"), args[1]);
                case "disband" -> filter(List.of("confirm"), args[1]);
                case "admin" -> filter(List.of("disband", "audit", "convert", "migrate"), args[1]);
                default -> List.of();
            };
        }
        if (args.length == 3) {
            return switch (sub) {
                case "settings" -> switch (args[1].toLowerCase(Locale.ROOT)) {
                    case "join_mode" -> filter(List.of("open", "apply", "invite_only"), args[2]);
                    case "invite_permission", "tp_permission" -> filter(List.of("leader", "all"), args[2]);
                    case "chat_enabled", "bonus_enabled" -> filter(List.of("on", "off"), args[2]);
                    default -> List.of();
                };
                case "role" -> args[1].equalsIgnoreCase("set") ? onlineNames(args[2]) : List.of();
                case "admin" -> switch (args[1].toLowerCase(Locale.ROOT)) {
                    case "disband", "audit" -> filter(teamNames(), args[2]);
                    case "convert" -> filter(List.of("file", "database"), args[2]);
                    case "migrate" -> filter(List.of("dungeon"), args[2]);
                    default -> List.of();
                };
                default -> List.of();
            };
        }
        if (args.length == 4) {
            return switch (sub) {
                case "role" -> args[1].equalsIgnoreCase("set") ? filter(teams.roleIds(), args[3]) : List.of();
                case "admin" -> {
                    if (args[1].equalsIgnoreCase("convert")) {
                        yield filter(List.of("database", "file"), args[3]);
                    }
                    if (args[1].equalsIgnoreCase("audit")) {
                        yield onlineNames(args[3]);
                    }
                    yield List.of();
                }
                default -> List.of();
            };
        }
        return List.of();
    }

    private List<String> onlineNames(String prefix) {
        List<String> names = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getName().toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) {
                names.add(player.getName());
            }
        }
        return names;
    }

    private List<String> teamNames() {
        List<String> names = new ArrayList<>();
        teams.registry().teams().forEach(team -> names.add(team.name()));
        return names;
    }

    private List<String> filter(List<String> candidates, String prefix) {
        List<String> result = new ArrayList<>();
        for (String candidate : candidates) {
            if (candidate.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) {
                result.add(candidate);
            }
        }
        return result;
    }
}
