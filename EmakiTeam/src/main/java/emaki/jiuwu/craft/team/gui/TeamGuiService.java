package emaki.jiuwu.craft.team.gui;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.corelib.EmakiCoreLibPlugin;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.execution.ExecutionDispatcher;
import emaki.jiuwu.craft.corelib.gui.GuiOpenRequest;
import emaki.jiuwu.craft.corelib.gui.GuiPagination;
import emaki.jiuwu.craft.corelib.gui.GuiService;
import emaki.jiuwu.craft.corelib.gui.GuiSession;
import emaki.jiuwu.craft.corelib.gui.GuiSlot;
import emaki.jiuwu.craft.corelib.gui.GuiTemplate;
import emaki.jiuwu.craft.corelib.gui.GuiTemplateLoader;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.team.api.Result;
import emaki.jiuwu.craft.team.api.TeamJoinMode;
import emaki.jiuwu.craft.team.api.TeamMemberView;
import emaki.jiuwu.craft.team.api.TeamSnapshot;
import emaki.jiuwu.craft.team.api.TeleportRequestView;
import emaki.jiuwu.craft.team.config.AppConfig;
import emaki.jiuwu.craft.team.domain.RoleDef;
import emaki.jiuwu.craft.team.domain.RoleMatrix;
import emaki.jiuwu.craft.team.domain.TeamInvite;
import emaki.jiuwu.craft.team.domain.TeamRecord;
import emaki.jiuwu.craft.team.service.RenameInputService;
import emaki.jiuwu.craft.team.service.TeamChatService;
import emaki.jiuwu.craft.team.service.TeamService;
import emaki.jiuwu.craft.team.service.TeleportService;

public final class TeamGuiService {

    static final String KEY_PAGE_INDEX = "page_index";
    static final String KEY_CONFIRM_ACTION = "confirm_action_key";
    static final String KEY_CONFIRM_ARGS = "confirm_args";
    static final String TEMPLATE_MAIN = "team_main";
    static final String TEMPLATE_MEMBERS = "team_members";
    static final String TEMPLATE_INVITES = "team_invites";
    static final String TEMPLATE_SETTINGS = "team_settings";
    static final String TEMPLATE_TELEPORT = "team_teleport";
    static final String TEMPLATE_CONFIRM = "team_confirm";
    static final String TYPE_MEMBER_ENTRY = "member_entry";
    static final String TYPE_INVITE_ENTRY = "invite_entry";
    static final String TYPE_TP_TO_ENTRY = "tp_to_entry";
    static final String TYPE_TP_HERE_ENTRY = "tp_here_entry";

    static final String ACTION_LEAVE = "leave";
    static final String ACTION_KICK = "kick";
    static final String ACTION_TRANSFER = "transfer";
    static final String ACTION_DISBAND = "disband";
    static final String ACTION_JOIN_MODE = "join_mode";
    static final String ACTION_REVOKE_INVITE = "revoke_invite";
    static final String ACTION_TPAHERE_BATCH = "tpahere_batch";
    static final String ACTION_TP_PERMISSION = "tp_permission";
    static final String ACTION_INVITE_PERMISSION = "invite_permission";
    static final String ACTION_CHAT_ENABLED = "chat_enabled";
    static final String ACTION_BONUS_ENABLED = "bonus_enabled";

    private static final Set<String> CONFIRM_ACTIONS = Set.of(
            ACTION_LEAVE, ACTION_KICK, ACTION_TRANSFER, ACTION_DISBAND, ACTION_JOIN_MODE,
            ACTION_REVOKE_INVITE, ACTION_TPAHERE_BATCH, ACTION_TP_PERMISSION,
            ACTION_INVITE_PERMISSION, ACTION_CHAT_ENABLED, ACTION_BONUS_ENABLED);
    private static final List<String> TEMPLATE_FILES = List.of(
            "team_main.yml", "team_members.yml", "team_invites.yml",
            "team_settings.yml", "team_teleport.yml", "team_confirm.yml");

    private final JavaPlugin plugin;
    private final TeamService teams;
    private final TeleportService teleports;
    private final TeamChatService chat;
    private final MessageService messages;
    private final Supplier<AppConfig> config;
    private final RenameInputService renameInputs;
    private final GuiService guiService;
    private final GuiTemplateLoader templates;
    private final TeamGuiRenderer renderer;
    private final TeamGuiHandler handler;
    private final Map<UUID, List<TeamMemberView>> memberSnapshots = new ConcurrentHashMap<>();
    private final Map<UUID, List<InviteEntry>> inviteSnapshots = new ConcurrentHashMap<>();
    private final Map<UUID, TeleportView> teleportSnapshots = new ConcurrentHashMap<>();

    public TeamGuiService(JavaPlugin plugin, TeamService teams, TeleportService teleports,
            TeamChatService chat, MessageService messages, Supplier<AppConfig> config,
            RenameInputService renameInputs) {
        this.plugin = plugin;
        this.teams = teams;
        this.teleports = teleports;
        this.chat = chat;
        this.messages = messages;
        this.config = config;
        this.renameInputs = renameInputs;
        EmakiCoreLibPlugin coreLib = EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class);
        ExecutionDispatcher dispatcher = EmakiCoreLibApi.requireService(ExecutionDispatcher.class);
        releaseTemplates();
        this.templates = new GuiTemplateLoader(plugin);
        this.templates.load();
        this.guiService = new GuiService(plugin, dispatcher, coreLib.asyncTaskScheduler(),
                coreLib.performanceMonitor(), coreLib.guiBackend());
        this.renderer = new TeamGuiRenderer(this);
        this.handler = new TeamGuiHandler(this);
        plugin.getServer().getPluginManager().registerEvents(guiService, plugin);
    }

    public void openMain(Player player) {
        if (player == null) {
            return;
        }
        if (!requireTeam(player)) {
            return;
        }
        Map<String, Object> replacements = baseReplacements();
        open(player, TEMPLATE_MAIN, replacements);
    }

    public void openMembers(Player player) {
        if (player == null) {
            return;
        }
        if (!requireTeam(player)) {
            return;
        }
        List<TeamMemberView> members = sortedMembers(player.getUniqueId());
        memberSnapshots.put(player.getUniqueId(), members);
        GuiTemplate template = templates.get(TEMPLATE_MEMBERS);
        int totalPages = GuiPagination.totalPages(members.size(), GuiPagination.pageSize(template, TYPE_MEMBER_ENTRY));
        Map<String, Object> replacements = baseReplacements();
        replacements.put(KEY_PAGE_INDEX, 0);
        replacements.put("page", 1);
        replacements.put("current_page", 1);
        replacements.put("total_pages", totalPages);
        replacements.put("count", members.size());
        if (open(player, TEMPLATE_MEMBERS, replacements) == null) {
            memberSnapshots.remove(player.getUniqueId());
        }
    }

    public void openInvites(Player player) {
        if (player == null) {
            return;
        }
        List<InviteEntry> entries = inviteEntries(player.getUniqueId());
        inviteSnapshots.put(player.getUniqueId(), entries);
        GuiTemplate template = templates.get(TEMPLATE_INVITES);
        int totalPages = GuiPagination.totalPages(entries.size(), GuiPagination.pageSize(template, TYPE_INVITE_ENTRY));
        Map<String, Object> replacements = baseReplacements();
        replacements.put(KEY_PAGE_INDEX, 0);
        replacements.put("page", 1);
        replacements.put("current_page", 1);
        replacements.put("total_pages", totalPages);
        replacements.put("count", entries.size());
        if (open(player, TEMPLATE_INVITES, replacements) == null) {
            inviteSnapshots.remove(player.getUniqueId());
        }
    }

    public void openSettings(Player player) {
        if (player == null) {
            return;
        }
        if (!requireTeam(player)) {
            return;
        }
        open(player, TEMPLATE_SETTINGS, baseReplacements());
    }

    public void openTeleport(Player player) {
        if (player == null) {
            return;
        }
        if (!requireTeam(player)) {
            return;
        }
        UUID viewer = player.getUniqueId();
        TeamSnapshot snapshot = teams.snapshotOf(viewer);
        List<TeamMemberView> toList = new ArrayList<>();
        List<TeamMemberView> hereList = new ArrayList<>();
        for (TeamMemberView member : snapshot.members()) {
            if (!member.online()) {
                continue;
            }
            toList.add(member);
            if (!member.playerId().equals(viewer)) {
                hereList.add(member);
            }
        }
        List<TeleportRequestView> incoming = teleports.pendingOf(viewer);
        List<TeleportRequestView> outgoing = teleports.pendingFrom(viewer);
        TeleportView view = new TeleportView(List.copyOf(toList), List.copyOf(hereList),
                List.copyOf(incoming), List.copyOf(outgoing));
        teleportSnapshots.put(viewer, view);
        GuiTemplate template = templates.get(TEMPLATE_TELEPORT);
        int entries = Math.max(view.toList().size(), view.hereList().size());
        int totalPages = GuiPagination.totalPages(entries, GuiPagination.pageSize(template, TYPE_TP_TO_ENTRY));
        Map<String, Object> replacements = baseReplacements();
        replacements.put(KEY_PAGE_INDEX, 0);
        replacements.put("page", 1);
        replacements.put("current_page", 1);
        replacements.put("total_pages", totalPages);
        replacements.put("count", entries);
        if (open(player, TEMPLATE_TELEPORT, replacements) == null) {
            teleportSnapshots.remove(viewer);
        }
    }

    public void openConfirm(Player player, String action, List<String> args) {
        if (player == null) {
            return;
        }
        String normalized = action == null ? "" : action.toLowerCase(Locale.ROOT).trim();
        List<String> safeArgs = args == null ? List.of() : List.copyOf(args);
        if (!CONFIRM_ACTIONS.contains(normalized) || !validArgs(normalized, safeArgs)) {
            messages.send(player, "gui.confirm_invalid", Map.of("action", normalized));
            return;
        }
        if (!canRun(player, normalized, safeArgs)) {
            return;
        }
        Map<String, Object> replacements = baseReplacements();
        replacements.put(KEY_CONFIRM_ACTION, normalized);
        replacements.put(KEY_CONFIRM_ARGS, safeArgs);
        replacements.put("confirm_action", messages.message("gui.action_" + normalized, Map.of()));
        replacements.put("confirm_count", affectedCount(player, normalized, safeArgs));
        replacements.put("confirm_target", targetName(player, normalized, safeArgs));
        open(player, TEMPLATE_CONFIRM, replacements);
    }

    public void shutdown() {
        guiService.closeAll();
        memberSnapshots.clear();
        inviteSnapshots.clear();
        teleportSnapshots.clear();
    }

    void refresh(GuiSession session) {
        if (session == null || session.viewer() == null) {
            return;
        }
        Player player = session.viewer();
        UUID viewer = player.getUniqueId();
        String templateId = session.template().id();
        switch (templateId) {
            case TEMPLATE_MEMBERS -> {
                List<TeamMemberView> members = sortedMembers(viewer);
                memberSnapshots.put(viewer, members);
                clampPage(session, members.size(), TYPE_MEMBER_ENTRY);
            }
            case TEMPLATE_INVITES -> {
                List<InviteEntry> entries = inviteEntries(viewer);
                inviteSnapshots.put(viewer, entries);
                clampPage(session, entries.size(), TYPE_INVITE_ENTRY);
            }
            case TEMPLATE_TELEPORT -> {
                TeleportView view = teleportSnapshots.get(viewer);
                int entries = view == null ? 0 : Math.max(view.toList().size(), view.hereList().size());
                clampPage(session, entries, TYPE_TP_TO_ENTRY);
            }
            default -> {
            }
        }
        session.refresh();
    }

    void setPage(GuiSession session, int page) {
        if (session == null) {
            return;
        }
        int totalPages = totalPages(session);
        session.putReplacement(KEY_PAGE_INDEX, Math.max(0, Math.min(totalPages - 1, page)));
    }

    int page(GuiSession session) {
        Object raw = session == null ? null : session.replacements().get(KEY_PAGE_INDEX);
        if (raw instanceof Number number) {
            return Math.max(0, number.intValue());
        }
        return 0;
    }

    int totalPages(GuiSession session) {
        if (session == null) {
            return 1;
        }
        Object raw = session.replacements().get("total_pages");
        if (raw instanceof Number number) {
            return Math.max(1, number.intValue());
        }
        return 1;
    }

    int entryIndex(GuiSession session, GuiTemplate.ResolvedSlot resolved) {
        int offset = 0;
        String type = resolved.definition().type();
        for (GuiSlot slot : session.template().slotsByType(type)) {
            if (slot.key().equals(resolved.definition().key())) {
                return page(session) * Math.max(1, GuiPagination.pageSize(session.template(), type))
                        + offset + resolved.slotIndex();
            }
            offset += slot.slots().size();
        }
        return page(session) * Math.max(1, GuiPagination.pageSize(session.template(), type)) + resolved.slotIndex();
    }

    void executeConfirm(GuiSession session) {
        if (session == null || session.viewer() == null) {
            return;
        }
        Player player = session.viewer();
        Object actionRaw = session.replacements().get(KEY_CONFIRM_ACTION);
        Object argsRaw = session.replacements().get(KEY_CONFIRM_ARGS);
        String action = actionRaw == null ? "" : actionRaw.toString();
        List<String> args = parseArgs(argsRaw);
        if (!CONFIRM_ACTIONS.contains(action) || !validArgs(action, args)) {
            messages.send(player, "gui.confirm_invalid", Map.of("action", action));
            return;
        }
        if (!canRun(player, action, args)) {
            return;
        }
        UUID viewer = player.getUniqueId();
        switch (action) {
            case ACTION_LEAVE -> {
                if (report(player, teams.leaveTeam(viewer))) {
                    player.closeInventory();
                }
            }
            case ACTION_KICK -> {
                UUID target = parseUuid(args.get(0));
                if (target == null) {
                    messages.send(player, "gui.confirm_invalid", Map.of("action", action));
                    return;
                }
                if (report(player, teams.kick(viewer, target))) {
                    openMembers(player);
                }
            }
            case ACTION_TRANSFER -> {
                UUID target = parseUuid(args.get(0));
                if (target == null) {
                    messages.send(player, "gui.confirm_invalid", Map.of("action", action));
                    return;
                }
                if (report(player, teams.transferLeadership(viewer, target))) {
                    openMembers(player);
                }
            }
            case ACTION_DISBAND -> {
                if (report(player, teams.disband(viewer, true))) {
                    player.closeInventory();
                }
            }
            case ACTION_JOIN_MODE -> {
                TeamJoinMode mode = TeamJoinMode.fromId(args.get(0));
                if (mode == null) {
                    messages.send(player, "gui.settings_invalid", Map.of("value", args.get(0)));
                    openSettings(player);
                    return;
                }
                if (report(player, teams.setJoinMode(viewer, mode))) {
                    openSettings(player);
                }
            }
            case ACTION_REVOKE_INVITE -> {
                UUID inviteId = parseUuid(args.get(0));
                TeamInvite invite = inviteId == null ? null : teams.registry().invite(inviteId);
                if (invite == null || !canRevoke(player, invite)) {
                    messages.send(player, "gui.confirm_invalid", Map.of("action", action));
                    return;
                }
                teams.registry().removeInvite(invite.id());
                teams.requestSave();
                UUID other = invite.from().equals(viewer) ? invite.to() : invite.from();
                org.bukkit.entity.Player online = org.bukkit.Bukkit.getPlayer(other);
                teams.auditService().record(invite.teamId(), viewer, player.getName(), "invite_revoke",
                        online == null ? String.valueOf(other) : online.getName(),
                        invite.type() == TeamInvite.Type.APPLY ? "apply" : "invite", "ok");
                messages.send(player, "gui.revoke_done", Map.of());
                openInvites(player);
            }
            case ACTION_TPAHERE_BATCH -> {
                if (report(player, teleports.requestHere(viewer))) {
                    openTeleport(player);
                }
            }
            case ACTION_TP_PERMISSION -> {
                if (report(player, teams.setTeleportPermission(viewer, Boolean.parseBoolean(args.get(0))))) {
                    openSettings(player);
                }
            }
            case ACTION_INVITE_PERMISSION -> {
                if (report(player, teams.setInvitePermission(viewer, Boolean.parseBoolean(args.get(0))))) {
                    openSettings(player);
                }
            }
            case ACTION_CHAT_ENABLED -> {
                if (report(player, teams.setChatEnabled(viewer, Boolean.parseBoolean(args.get(0))))) {
                    openSettings(player);
                }
            }
            case ACTION_BONUS_ENABLED -> {
                if (report(player, teams.setBonusEnabled(viewer, Boolean.parseBoolean(args.get(0))))) {
                    openSettings(player);
                }
            }
            default -> messages.send(player, "gui.confirm_invalid", Map.of("action", action));
        }
    }

    boolean canRun(Player player, String action, List<String> args) {
        UUID viewer = player.getUniqueId();
        switch (action) {
            case ACTION_LEAVE -> {
                if (!requireTeam(player)) {
                    return false;
                }
                return requirePermission(player, "emakiteam.leave");
            }
            case ACTION_KICK, ACTION_TRANSFER -> {
                if (!requireTeam(player)) {
                    return false;
                }
                String permission = action.equals(ACTION_KICK) ? "emakiteam.kick" : "emakiteam.transfer";
                if (!requirePermission(player, permission)) {
                    return false;
                }
                String actionName = action.equals(ACTION_KICK) ? RoleMatrix.ACTION_KICK : RoleMatrix.ACTION_TRANSFER;
                if (!hasTeamAction(player, actionName)) {
                    messages.send(player, "errors.not_leader", Map.of());
                    return false;
                }
                UUID target = args.isEmpty() ? null : parseUuid(args.get(0));
                TeamSnapshot snapshot = teams.snapshotOf(viewer);
                if (target == null || target.equals(viewer)) {
                    messages.send(player, "errors.target_is_self", Map.of());
                    return false;
                }
                boolean teammate = snapshot.members().stream().anyMatch(member -> member.playerId().equals(target));
                if (!teammate) {
                    messages.send(player, "errors.target_not_teammate", Map.of());
                    return false;
                }
                return true;
            }
            case ACTION_DISBAND -> {
                if (!requireTeam(player)) {
                    return false;
                }
                if (!requirePermission(player, "emakiteam.disband")) {
                    return false;
                }
                if (!hasTeamAction(player, RoleMatrix.ACTION_DISBAND)) {
                    messages.send(player, "errors.not_leader", Map.of());
                    return false;
                }
                return true;
            }
            case ACTION_JOIN_MODE, ACTION_CHAT_ENABLED, ACTION_BONUS_ENABLED -> {
                if (!requireTeam(player)) {
                    return false;
                }
                if (!requirePermission(player, "emakiteam.settings")) {
                    return false;
                }
                if (!hasTeamAction(player, RoleMatrix.ACTION_SETTINGS)) {
                    messages.send(player, "errors.not_leader", Map.of());
                    return false;
                }
                return true;
            }
            case ACTION_TP_PERMISSION -> {
                if (!requireTeam(player)) {
                    return false;
                }
                if (!requirePermission(player, "emakiteam.tp.permission")) {
                    return false;
                }
                return requireLeader(player);
            }
            case ACTION_INVITE_PERMISSION -> {
                if (!requireTeam(player)) {
                    return false;
                }
                if (!requirePermission(player, "emakiteam.invite.permission")) {
                    return false;
                }
                return requireLeader(player);
            }
            case ACTION_REVOKE_INVITE -> {
                UUID inviteId = args.isEmpty() ? null : parseUuid(args.get(0));
                TeamInvite invite = inviteId == null ? null : teams.registry().invite(inviteId);
                if (invite == null) {
                    messages.send(player, "gui.confirm_invalid", Map.of("action", action));
                    return false;
                }
                return canRevoke(player, invite);
            }
            case ACTION_TPAHERE_BATCH -> {
                return requireTeam(player);
            }
            default -> {
                messages.send(player, "gui.confirm_invalid", Map.of("action", action));
                return false;
            }
        }
    }

    boolean canApprove(Player player, TeamInvite invite) {
        if (invite == null || invite.type() != TeamInvite.Type.APPLY) {
            return false;
        }
        UUID viewer = player.getUniqueId();
        TeamRecord team = teams.registry().teamOf(viewer);
        if (team == null || !team.id().equals(invite.teamId())) {
            return false;
        }
        return team.isLeader(viewer) || team.inviteAll() || player.hasPermission("emakiteam.invite");
    }

    boolean canRevoke(Player player, TeamInvite invite) {
        if (invite == null || invite.isExpired(System.currentTimeMillis())) {
            return false;
        }
        UUID viewer = player.getUniqueId();
        if (invite.from().equals(viewer)) {
            return true;
        }
        return invite.type() == TeamInvite.Type.INVITE && invite.to().equals(viewer);
    }

    void onViewClosed(UUID viewer) {
        if (viewer == null) {
            return;
        }
        memberSnapshots.remove(viewer);
        inviteSnapshots.remove(viewer);
        teleportSnapshots.remove(viewer);
    }

    void toggleChat(Player player) {
        boolean enabled = chat.toggle(player.getUniqueId());
        messages.send(player, enabled ? "chat.toggled_on" : "chat.toggled_off", Map.of());
    }

    TeamService teams() {
        return teams;
    }

    TeleportService teleports() {
        return teleports;
    }

    TeamChatService chat() {
        return chat;
    }

    RenameInputService renameInputs() {
        return renameInputs;
    }

    MessageService messages() {
        return messages;
    }

    Supplier<AppConfig> config() {
        return config;
    }

    GuiService guiService() {
        return guiService;
    }

    List<TeamMemberView> memberSnapshot(UUID viewer) {
        return viewer == null ? null : memberSnapshots.get(viewer);
    }

    List<InviteEntry> inviteSnapshot(UUID viewer) {
        return viewer == null ? null : inviteSnapshots.get(viewer);
    }

    TeleportView teleportSnapshot(UUID viewer) {
        return viewer == null ? null : teleportSnapshots.get(viewer);
    }

    private GuiSession open(Player player, String templateId, Map<String, Object> replacements) {
        GuiTemplate template = templates.get(templateId);
        if (template == null) {
            messages.send(player, "gui.open_failed", Map.of("id", templateId));
            return null;
        }
        GuiSession session = guiService.open(new GuiOpenRequest(
                plugin, player, template, replacements, renderer, handler));
        if (session == null) {
            messages.send(player, "gui.open_failed", Map.of("id", templateId));
        }
        return session;
    }

    private void releaseTemplates() {
        for (String file : TEMPLATE_FILES) {
            File target = new File(plugin.getDataFolder(), "gui/" + file);
            if (target.exists()) {
                continue;
            }
            try {
                plugin.saveResource("gui/" + file, false);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private Map<String, Object> baseReplacements() {
        Map<String, Object> replacements = new LinkedHashMap<>();
        replacements.put("gui_main_title", messages.message("gui.main_title", Map.of()));
        replacements.put("gui_members_title", messages.message("gui.members_title", Map.of()));
        replacements.put("gui_invites_title", messages.message("gui.invites_title", Map.of()));
        replacements.put("gui_settings_title", messages.message("gui.settings_title", Map.of()));
        replacements.put("gui_teleport_title", messages.message("gui.teleport_title", Map.of()));
        replacements.put("gui_confirm_title", messages.message("gui.confirm_title", Map.of()));
        return replacements;
    }

    private boolean requireTeam(Player player) {
        if (teams.snapshotOf(player.getUniqueId()).isEmpty()) {
            messages.send(player, "errors.not_in_team", Map.of());
            return false;
        }
        return true;
    }

    private boolean requirePermission(Player player, String permission) {
        if (!player.hasPermission(permission)) {
            messages.send(player, "command.no_permission", Map.of());
            return false;
        }
        return true;
    }

    private boolean requireLeader(Player player) {
        TeamSnapshot snapshot = teams.snapshotOf(player.getUniqueId());
        if (!snapshot.leaderId().equals(player.getUniqueId())) {
            messages.send(player, "errors.not_leader", Map.of());
            return false;
        }
        return true;
    }

    private boolean hasTeamAction(Player player, String action) {
        RoleDef role = config.get().team().roles().byId(teams.roleOf(player.getUniqueId()));
        return RoleMatrix.can(role, action);
    }

    private boolean report(Player player, Result<?> result) {
        if (!result.isSuccess()) {
            messages.send(player, result.messageKey(), result.args());
            return false;
        }
        return true;
    }

    private List<TeamMemberView> sortedMembers(UUID viewer) {
        List<TeamMemberView> members = new ArrayList<>(teams.snapshotOf(viewer).members());
        members.sort((left, right) -> {
            int byPriority = Integer.compare(priorityOf(right.roleId()), priorityOf(left.roleId()));
            if (byPriority != 0) {
                return byPriority;
            }
            return Long.compare(left.joinedAt(), right.joinedAt());
        });
        return List.copyOf(members);
    }

    private int priorityOf(String roleId) {
        RoleDef role = config.get().team().roles().byId(roleId);
        return role == null ? 0 : role.priority();
    }

    private List<InviteEntry> inviteEntries(UUID viewer) {
        long now = System.currentTimeMillis();
        TeamRecord team = teams.registry().teamOf(viewer);
        List<InviteEntry> entries = new ArrayList<>();
        for (TeamInvite invite : teams.registry().invitesSnapshot()) {
            if (invite.isExpired(now)) {
                continue;
            }
            if (invite.type() == TeamInvite.Type.INVITE && invite.to().equals(viewer)) {
                entries.add(new InviteEntry(invite, InviteKind.INBOX_INVITE));
                continue;
            }
            if (invite.type() == TeamInvite.Type.INVITE && invite.from().equals(viewer)) {
                entries.add(new InviteEntry(invite, InviteKind.OUTBOX_INVITE));
                continue;
            }
            if (invite.type() == TeamInvite.Type.APPLY && invite.from().equals(viewer)) {
                entries.add(new InviteEntry(invite, InviteKind.OUTBOX_APPLY));
                continue;
            }
            if (invite.type() == TeamInvite.Type.APPLY && team != null && team.id().equals(invite.teamId())
                    && (team.isLeader(viewer) || team.inviteAll())) {
                entries.add(new InviteEntry(invite, InviteKind.TEAM_APPLY));
            }
        }
        return List.copyOf(entries);
    }

    private void clampPage(GuiSession session, int count, String entryType) {
        int totalPages = GuiPagination.totalPages(count,
                GuiPagination.pageSize(session.template(), entryType));
        session.putReplacement(KEY_PAGE_INDEX, Math.max(0, Math.min(totalPages - 1, page(session))));
    }

    private boolean validArgs(String action, List<String> args) {
        switch (action) {
            case ACTION_KICK, ACTION_TRANSFER, ACTION_REVOKE_INVITE -> {
                return args.size() == 1 && parseUuid(args.get(0)) != null;
            }
            case ACTION_JOIN_MODE -> {
                return args.size() == 1 && TeamJoinMode.fromId(args.get(0)) != null;
            }
            case ACTION_TP_PERMISSION, ACTION_INVITE_PERMISSION, ACTION_CHAT_ENABLED, ACTION_BONUS_ENABLED -> {
                return args.size() == 1 && ("true".equalsIgnoreCase(args.get(0)) || "false".equalsIgnoreCase(args.get(0)));
            }
            default -> {
                return args.isEmpty();
            }
        }
    }

    private List<String> parseArgs(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<String> result = new ArrayList<>(list.size());
        for (Object value : list) {
            result.add(value == null ? "" : value.toString());
        }
        return result;
    }

    private int affectedCount(Player player, String action, List<String> args) {
        TeamSnapshot snapshot = teams.snapshotOf(player.getUniqueId());
        switch (action) {
            case ACTION_TPAHERE_BATCH -> {
                int count = 0;
                for (TeamMemberView member : snapshot.members()) {
                    if (!member.playerId().equals(player.getUniqueId()) && member.online()) {
                        count++;
                    }
                }
                return count;
            }
            case ACTION_KICK, ACTION_TRANSFER, ACTION_LEAVE, ACTION_REVOKE_INVITE -> {
                return 1;
            }
            default -> {
                return snapshot.members().size();
            }
        }
    }

    private String targetName(Player player, String action, List<String> args) {
        if (args.isEmpty()) {
            return "";
        }
        UUID target = parseUuid(args.get(0));
        if (target == null) {
            return args.get(0);
        }
        TeamSnapshot snapshot = teams.snapshotOf(player.getUniqueId());
        for (TeamMemberView member : snapshot.members()) {
            if (member.playerId().equals(target)) {
                return member.name();
            }
        }
        return args.get(0);
    }

    private UUID parseUuid(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    enum InviteKind {
        INBOX_INVITE,
        TEAM_APPLY,
        OUTBOX_INVITE,
        OUTBOX_APPLY
    }

    record InviteEntry(TeamInvite invite, InviteKind kind) {
    }

    record TeleportView(List<TeamMemberView> toList, List<TeamMemberView> hereList,
            List<TeleportRequestView> incoming, List<TeleportRequestView> outgoing) {
    }
}
