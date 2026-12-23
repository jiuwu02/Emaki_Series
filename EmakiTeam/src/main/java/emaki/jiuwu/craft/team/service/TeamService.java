package emaki.jiuwu.craft.team.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.condition.ConditionContext;
import emaki.jiuwu.craft.corelib.api.condition.ConditionEvaluator;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.economy.EconomyManager;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.team.api.Result;
import emaki.jiuwu.craft.team.api.TeamErrorCodes;
import emaki.jiuwu.craft.team.api.TeamJoinMode;
import emaki.jiuwu.craft.team.api.TeamSettingsView;
import emaki.jiuwu.craft.team.api.TeamSnapshot;
import emaki.jiuwu.craft.team.api.event.TeamCreateEvent;
import emaki.jiuwu.craft.team.api.event.TeamDisbandEvent;
import emaki.jiuwu.craft.team.api.event.TeamJoinEvent;
import emaki.jiuwu.craft.team.api.event.TeamKickEvent;
import emaki.jiuwu.craft.team.api.event.TeamLeaveEvent;
import emaki.jiuwu.craft.team.api.event.TeamRoleChangeEvent;
import emaki.jiuwu.craft.team.api.event.TeamSnapshotChangedEvent;
import emaki.jiuwu.craft.team.api.event.TeamTransferEvent;
import emaki.jiuwu.craft.team.audit.AuditService;
import emaki.jiuwu.craft.team.config.AppConfig;
import emaki.jiuwu.craft.team.domain.Limits;
import emaki.jiuwu.craft.team.domain.NameRules;
import emaki.jiuwu.craft.team.domain.RoleDef;
import emaki.jiuwu.craft.team.domain.RoleMatrix;
import emaki.jiuwu.craft.team.domain.TeamInvite;
import emaki.jiuwu.craft.team.domain.TeamMember;
import emaki.jiuwu.craft.team.domain.TeamRecord;
import emaki.jiuwu.craft.team.registry.TeamRegistry;
import emaki.jiuwu.craft.team.storage.TeamStore;

public final class TeamService {

    private final Plugin plugin;
    private final TeamRegistry registry;
    private volatile TeamStore store;
    private final Supplier<AppConfig> config;
    private final MessageAccess messages;
    private final EconomyManager economy;
    private final EmakiScheduling scheduling;
    private final AuditService audit;
    private final WriteLeaseGate gate;
    private final DebugLoggerAccess debug;
    private final Map<UUID, Long> createCooldownUntil = new ConcurrentHashMap<>();
    private final AtomicBoolean saveScheduled = new AtomicBoolean();
    private volatile boolean dirty;

    public TeamService(Plugin plugin, TeamRegistry registry, TeamStore store, Supplier<AppConfig> config,
            MessageAccess messages, EconomyManager economy, EmakiScheduling scheduling, AuditService audit,
            WriteLeaseGate gate, DebugLoggerAccess debug) {
        this.plugin = plugin;
        this.registry = registry;
        this.store = store;
        this.config = config;
        this.messages = messages;
        this.economy = economy;
        this.scheduling = scheduling;
        this.audit = audit;
        this.gate = gate;
        this.debug = debug;
    }

    public AuditService auditService() {
        return audit;
    }

    public TeamRegistry registry() {
        return registry;
    }

    public TeamStore store() {
        return store;
    }

    public void setStore(TeamStore store) {
        this.store = store;
    }

    public TeamSnapshot snapshotOf(UUID player) {
        TeamRecord team = registry.teamOf(player);
        return team == null ? TeamSnapshot.empty() : snapshot(team);
    }

    public TeamSnapshot snapshotById(UUID teamId) {
        TeamRecord team = registry.team(teamId);
        return team == null ? TeamSnapshot.empty() : snapshot(team);
    }

    public TeamSnapshot snapshot(TeamRecord team) {
        return registry.snapshot(team, this::isOnline);
    }

    public TeamSettingsView settingsOf(UUID teamId) {
        TeamRecord team = registry.team(teamId);
        if (team == null) {
            return null;
        }
        return new TeamSettingsView(team.id(), team.displayName(), team.chatEnabled(), team.bonusEnabled(),
                team.joinMode(), team.inviteAll(), team.teleportAll());
    }

    public String roleOf(UUID player) {
        TeamRecord team = registry.teamOf(player);
        if (team == null) {
            return "";
        }
        TeamMember member = team.member(player);
        return member == null ? "" : member.roleId();
    }

    public java.util.List<String> roleIds() {
        return config.get().team().roles().ids();
    }

    private RoleDef roleOfMember(TeamRecord team, UUID player) {
        TeamMember member = team.member(player);
        return member == null ? null : config.get().team().roles().byId(member.roleId());
    }

    private boolean canAct(TeamRecord team, UUID actor, String... actions) {
        RoleDef role = roleOfMember(team, actor);
        for (String action : actions) {
            if (RoleMatrix.can(role, action)) {
                return true;
            }
        }
        return false;
    }

    public Result<Void> setRole(UUID caller, UUID target, String roleId) {
        TeamRecord team = registry.teamOf(caller);
        return audited(team, caller, "role_set", nameOf(target), roleId,
                () -> setRoleInternal(caller, target, roleId));
    }

    private Result<Void> setRoleInternal(UUID caller, UUID target, String roleId) {
        TeamRecord team = registry.teamOf(caller);
        if (team == null) {
            return err(TeamErrorCodes.NOT_IN_TEAM);
        }
        if (!team.isLeader(caller) || !canAct(team, caller, RoleMatrix.ACTION_ROLE_ASSIGN)) {
            return err(TeamErrorCodes.NOT_LEADER);
        }
        if (caller.equals(target)) {
            return err(TeamErrorCodes.TARGET_IS_SELF);
        }
        if (!team.contains(target)) {
            return err(TeamErrorCodes.TARGET_NOT_TEAMMATE);
        }
        RoleDef newRole = config.get().team().roles().byId(roleId);
        if (newRole == null) {
            return err(TeamErrorCodes.ROLE_NOT_FOUND);
        }
        if (!RoleMatrix.canManage(roleOfMember(team, caller), newRole)) {
            return err(TeamErrorCodes.ROLE_DENIED);
        }
        TeamMember member = team.member(target);
        String oldRole = member.roleId();
        if (oldRole.equals(roleId)) {
            return Result.ok(null);
        }
        team.addMember(member.withRole(roleId));
        team.bumpVersion();
        requestSave();
        callEvent(new TeamRoleChangeEvent(team.id(), target, oldRole, roleId));
        fireChanged(team);
        msg(target, "role.changed_self", Map.of("role", newRole.display(), "team", team.name()));
        broadcastTeam(team, "role.changed_notify", Map.of("player", nameOf(target), "role", newRole.display()), target);
        return Result.ok(null);
    }

    public Result<Void> setChatEnabled(UUID caller, boolean enabled) {
        TeamRecord team = registry.teamOf(caller);
        return audited(team, caller, "chat_enabled", team == null ? "" : team.name(),
                enabled ? "on" : "off",
                () -> setChatEnabledInternal(caller, enabled));
    }

    private Result<Void> setChatEnabledInternal(UUID caller, boolean enabled) {
        TeamRecord team = registry.teamOf(caller);
        if (team == null) {
            return err(TeamErrorCodes.NOT_IN_TEAM);
        }
        if (!canAct(team, caller, RoleMatrix.ACTION_SETTINGS)) {
            return err(TeamErrorCodes.NOT_LEADER);
        }
        team.setChatEnabled(enabled);
        team.bumpVersion();
        requestSave();
        fireChanged(team);
        broadcastTeam(team, "team.settings_changed",
                Map.of("key", "chat_enabled", "value", String.valueOf(enabled)), null);
        return Result.ok(null);
    }

    public Result<Void> setBonusEnabled(UUID caller, boolean enabled) {
        TeamRecord team = registry.teamOf(caller);
        return audited(team, caller, "bonus_enabled", team == null ? "" : team.name(),
                enabled ? "on" : "off",
                () -> setBonusEnabledInternal(caller, enabled));
    }

    private Result<Void> setBonusEnabledInternal(UUID caller, boolean enabled) {
        TeamRecord team = registry.teamOf(caller);
        if (team == null) {
            return err(TeamErrorCodes.NOT_IN_TEAM);
        }
        if (!canAct(team, caller, RoleMatrix.ACTION_SETTINGS)) {
            return err(TeamErrorCodes.NOT_LEADER);
        }
        team.setBonusEnabled(enabled);
        team.bumpVersion();
        requestSave();
        fireChanged(team);
        broadcastTeam(team, "team.settings_changed",
                Map.of("key", "bonus_enabled", "value", String.valueOf(enabled)), null);
        return Result.ok(null);
    }

    public Result<Void> setDisplayName(UUID caller, String rawName) {
        TeamRecord team = registry.teamOf(caller);
        return audited(team, caller, "display_name", team == null ? "" : team.name(), rawName,
                () -> setDisplayNameInternal(caller, rawName));
    }

    private Result<Void> setDisplayNameInternal(UUID caller, String rawName) {
        TeamRecord team = registry.teamOf(caller);
        if (team == null) {
            return err(TeamErrorCodes.NOT_IN_TEAM);
        }
        if (!canAct(team, caller, RoleMatrix.ACTION_SETTINGS)) {
            return err(TeamErrorCodes.NOT_LEADER);
        }
        String stripped = NameRules.stripMarkup(rawName);
        if (stripped.length() > 32) {
            return err(TeamErrorCodes.DISPLAY_NAME_INVALID);
        }
        team.setDisplayName(stripped);
        team.bumpVersion();
        requestSave();
        debug.log("team", caller, "team_renamed", Map.of("team", team.name(), "name", stripped));
        fireChanged(team);
        broadcastTeam(team, "team.settings_changed",
                Map.of("key", "display_name", "value", stripped), null);
        return Result.ok(null);
    }

    private void fireChanged(TeamRecord team) {
        callEvent(new TeamSnapshotChangedEvent(snapshot(team)));
    }

    public boolean isOnline(UUID playerId) {
        Player player = Bukkit.getPlayer(playerId);
        return player != null && player.isOnline();
    }

    public Result<TeamSnapshot> createTeam(UUID caller, String rawName) {
        if (!gate.canWrite(caller)) {
            return err(TeamErrorCodes.LEASE_UNAVAILABLE);
        }
        Result<TeamSnapshot> result = createTeamInternal(caller, rawName);
        UUID teamId = result.isSuccess() && result.value() != null ? result.value().teamId() : null;
        audit.record(teamId, caller, nameOf(caller), "create", rawName, "",
                result.isSuccess() ? "ok" : result.code());
        return result;
    }

    private Result<TeamSnapshot> createTeamInternal(UUID caller, String rawName) {
        AppConfig cfg = config.get();
        String stripped = NameRules.stripMarkup(rawName);
        if (stripped.isEmpty() || !NameRules.isCharsetValid(rawName)) {
            return err(TeamErrorCodes.TEAM_NAME_INVALID);
        }
        if (!NameRules.isLengthValid(rawName, cfg.team().nameMinLength(), cfg.team().nameMaxLength())) {
            return err(TeamErrorCodes.TEAM_NAME_LENGTH);
        }
        if (registry.teamOf(caller) != null) {
            return err(TeamErrorCodes.ALREADY_IN_TEAM);
        }
        if (registry.teamByName(stripped) != null) {
            return err(TeamErrorCodes.TEAM_NAME_TAKEN);
        }
        long now = System.currentTimeMillis();
        Long cooldown = createCooldownUntil.get(caller);
        if (cooldown != null && now < cooldown) {
            return err(TeamErrorCodes.TEAM_CREATE_COOLDOWN);
        }
        AppConfig.CreateSection create = cfg.team().create();
        Player player = Bukkit.getPlayer(caller);
        if (create.feeEnabled()) {
            if (player == null) {
                return err(TeamErrorCodes.INSUFFICIENT_FUNDS);
            }
            if (!economy.requireSupported(create.feeProvider(), create.feeCurrency()).success()
                    || economy.getBalance(player, create.feeProvider(), create.feeCurrency()) < create.feeAmount()) {
                return err(TeamErrorCodes.INSUFFICIENT_FUNDS);
            }
        }
        if (!conditionPasses(create.conditions(), player)) {
            return err(TeamErrorCodes.CREATE_CONDITION_UNMET);
        }
        if (create.feeEnabled() && player != null
                && !economy.remove(player, create.feeProvider(), create.feeCurrency(), create.feeAmount()).success()) {
            return err(TeamErrorCodes.INSUFFICIENT_FUNDS);
        }
        TeamJoinMode joinMode = TeamJoinMode.fromId(cfg.team().defaultJoinMode());
        if (joinMode == null) {
            joinMode = TeamJoinMode.APPLY;
        }
        int effectiveLimit = effectiveLimit(cfg, caller);
        TeamRecord team = new TeamRecord(UUID.randomUUID(), stripped, NameRules.normalize(stripped), now,
                caller, effectiveLimit, joinMode);
        team.addMember(new TeamMember(caller, nameOf(caller), cfg.team().roles().leaderId(), now));
        team.bumpVersion();
        registry.register(team);
        createCooldownUntil.put(caller, now + TimeUnit.SECONDS.toMillis(cfg.team().createCooldownSeconds()));
        requestSave();
        debug.log("team", caller, "team_created", Map.of("team", team.name(), "leader", nameOf(caller),
                "limit", String.valueOf(effectiveLimit)));
        callEvent(new TeamCreateEvent(team.id(), caller));
        fireChanged(team);
        msg(caller, "team.created", Map.of("team", team.name()));
        return Result.ok(snapshot(team));
    }

    public Result<TeamSnapshot> invite(UUID caller, UUID target) {
        return audited(registry.teamOf(caller), caller, "invite", nameOf(target), "",
                () -> inviteInternal(caller, target));
    }

    private Result<TeamSnapshot> inviteInternal(UUID caller, UUID target) {
        TeamRecord team = registry.teamOf(caller);
        if (team == null) {
            return err(TeamErrorCodes.NOT_IN_TEAM);
        }
        if (!team.inviteAll() && !canAct(team, caller, RoleMatrix.ACTION_INVITE, RoleMatrix.ACTION_APPROVE)) {
            return err(TeamErrorCodes.ROLE_DENIED);
        }
        if (caller.equals(target)) {
            return err(TeamErrorCodes.TARGET_IS_SELF);
        }
        if (!isOnline(target)) {
            return err(TeamErrorCodes.TARGET_OFFLINE);
        }
        if (registry.teamOf(target) != null) {
            return err(TeamErrorCodes.TARGET_IN_TEAM);
        }
        if (!Limits.allows(effectiveLimit(team), team.size())) {
            return err(TeamErrorCodes.TEAM_FULL);
        }
        long now = System.currentTimeMillis();
        for (TeamInvite pending : registry.pendingInvitesFor(target, TeamInvite.Type.INVITE)) {
            if (pending.teamId().equals(team.id()) && !pending.isExpired(now)) {
                return err(TeamErrorCodes.INVITE_PENDING);
            }
        }
        TeamInvite invite = new TeamInvite(UUID.randomUUID(), team.id(), caller, target,
                TeamInvite.Type.INVITE, now,
                now + TimeUnit.SECONDS.toMillis(config.get().team().requestTtlSeconds()));
        registry.addInvite(invite);
        requestSave();
        msg(caller, "invite.sent", Map.of("target", nameOf(target), "team", team.name()));
        msg(target, "invite.received", Map.of("inviter", nameOf(caller), "team", team.name()));
        return Result.ok(snapshot(team));
    }

    public Result<TeamSnapshot> acceptInvite(UUID player, UUID inviter) {
        if (!gate.canWrite(player)) {
            return err(TeamErrorCodes.LEASE_UNAVAILABLE);
        }
        Result<TeamSnapshot> result = acceptInviteInternal(player, inviter);
        TeamRecord joined = registry.teamOf(player);
        UUID teamId = joined == null ? null : joined.id();
        audit.record(teamId, player, nameOf(player), "join", joined == null ? "" : joined.name(), "invite",
                result.isSuccess() ? "ok" : result.code());
        return result;
    }

    private Result<TeamSnapshot> acceptInviteInternal(UUID player, UUID inviter) {
        if (registry.teamOf(player) != null) {
            return err(TeamErrorCodes.ALREADY_IN_TEAM);
        }
        long now = System.currentTimeMillis();
        TeamInvite invite = selectInvite(player, inviter, TeamInvite.Type.INVITE, now);
        if (invite == null) {
            return registry.pendingInvitesFor(player, TeamInvite.Type.INVITE).isEmpty()
                    ? err(TeamErrorCodes.INVITE_NOT_FOUND) : err(TeamErrorCodes.INVITE_EXPIRED);
        }
        TeamRecord team = registry.team(invite.teamId());
        if (team == null) {
            registry.removeInvite(invite.id());
            return err(TeamErrorCodes.TEAM_NOT_FOUND);
        }
        if (!Limits.allows(effectiveLimit(team), team.size())) {
            return err(TeamErrorCodes.TEAM_FULL);
        }
        registry.removeInvite(invite.id());
        registry.clearInvitesFor(player, TeamInvite.Type.INVITE);
        joinInternal(team, player);
        msg(invite.from(), "invite.accepted_by", Map.of("target", nameOf(player), "team", team.name()));
        return Result.ok(snapshot(team));
    }

    public Result<Void> denyInvite(UUID player, UUID inviter) {
        if (!gate.canWrite(player)) {
            return err(TeamErrorCodes.LEASE_UNAVAILABLE);
        }
        TeamInvite pending = selectInvite(player, inviter, TeamInvite.Type.INVITE, System.currentTimeMillis());
        return audited(pending == null ? registry.teamOf(player) : registry.team(pending.teamId()), player,
                "invite_deny", nameOf(inviter), "",
                () -> denyInviteInternal(player, inviter));
    }

    private Result<Void> denyInviteInternal(UUID player, UUID inviter) {
        long now = System.currentTimeMillis();
        TeamInvite invite = selectInvite(player, inviter, TeamInvite.Type.INVITE, now);
        if (invite == null) {
            return err(TeamErrorCodes.INVITE_NOT_FOUND);
        }
        registry.removeInvite(invite.id());
        requestSave();
        msg(invite.from(), "invite.denied_by", Map.of("target", nameOf(player)));
        msg(player, "invite.denied_self", Map.of("team", nameOfTeam(invite.teamId())));
        return Result.ok(null);
    }

    public Result<Void> applyToTeam(UUID player, String teamName) {
        return audited(registry.teamByName(teamName), player, "apply", teamName, "",
                () -> applyToTeamInternal(player, teamName));
    }

    private Result<Void> applyToTeamInternal(UUID player, String teamName) {
        if (registry.teamOf(player) != null) {
            return err(TeamErrorCodes.ALREADY_IN_TEAM);
        }
        TeamRecord team = registry.teamByName(teamName);
        if (team == null) {
            return err(TeamErrorCodes.TEAM_NOT_FOUND);
        }
        if (team.joinMode() != TeamJoinMode.APPLY) {
            return err(TeamErrorCodes.MODE_FORBIDDEN);
        }
        if (!Limits.allows(effectiveLimit(team), team.size())) {
            return err(TeamErrorCodes.TEAM_FULL);
        }
        long now = System.currentTimeMillis();
        for (TeamInvite pending : registry.pendingInvitesFor(player, TeamInvite.Type.APPLY)) {
            if (!pending.isExpired(now)) {
                return err(TeamErrorCodes.INVITE_PENDING);
            }
        }
        if (registry.pendingInvitesFor(player, TeamInvite.Type.APPLY).size() >= config.get().team().applyLimit()) {
            return err(TeamErrorCodes.APPLY_LIMIT);
        }
        TeamInvite apply = new TeamInvite(UUID.randomUUID(), team.id(), player, team.leaderId(),
                TeamInvite.Type.APPLY, now,
                now + TimeUnit.SECONDS.toMillis(config.get().team().requestTtlSeconds()));
        registry.addInvite(apply);
        requestSave();
        msg(player, "apply.submitted", Map.of("team", team.name()));
        msg(team.leaderId(), "apply.received", Map.of("player", nameOf(player), "team", team.name()));
        return Result.ok(null);
    }

    public Result<TeamSnapshot> approveApply(UUID caller, UUID target) {
        return audited(registry.teamOf(caller), caller, "apply_approve", nameOf(target), "",
                () -> approveApplyInternal(caller, target));
    }

    private Result<TeamSnapshot> approveApplyInternal(UUID caller, UUID target) {
        TeamRecord team = registry.teamOf(caller);
        if (team == null) {
            return err(TeamErrorCodes.NOT_IN_TEAM);
        }
        if (!team.inviteAll() && !canAct(team, caller, RoleMatrix.ACTION_INVITE, RoleMatrix.ACTION_APPROVE)) {
            return err(TeamErrorCodes.ROLE_DENIED);
        }
        long now = System.currentTimeMillis();
        TeamInvite apply = null;
        for (TeamInvite pending : registry.pendingForTeam(team.id(), TeamInvite.Type.APPLY)) {
            if (pending.from().equals(target)) {
                apply = pending.isExpired(now) ? null : pending;
                break;
            }
        }
        if (apply == null) {
            return err(TeamErrorCodes.INVITE_NOT_FOUND);
        }
        if (registry.teamOf(target) != null) {
            registry.removeInvite(apply.id());
            return err(TeamErrorCodes.TARGET_IN_TEAM);
        }
        if (!Limits.allows(effectiveLimit(team), team.size())) {
            return err(TeamErrorCodes.TEAM_FULL);
        }
        registry.removeInvite(apply.id());
        joinInternal(team, target);
        return Result.ok(snapshot(team));
    }

    public Result<Void> rejectApply(UUID caller, UUID target) {
        return audited(registry.teamOf(caller), caller, "apply_reject", nameOf(target), "",
                () -> rejectApplyInternal(caller, target));
    }

    private Result<Void> rejectApplyInternal(UUID caller, UUID target) {
        TeamRecord team = registry.teamOf(caller);
        if (team == null) {
            return err(TeamErrorCodes.NOT_IN_TEAM);
        }
        if (!team.inviteAll() && !canAct(team, caller, RoleMatrix.ACTION_INVITE, RoleMatrix.ACTION_APPROVE)) {
            return err(TeamErrorCodes.ROLE_DENIED);
        }
        for (TeamInvite pending : registry.pendingForTeam(team.id(), TeamInvite.Type.APPLY)) {
            if (pending.from().equals(target)) {
                registry.removeInvite(pending.id());
                requestSave();
                msg(target, "apply.rejected", Map.of("team", team.name()));
                return Result.ok(null);
            }
        }
        return err(TeamErrorCodes.INVITE_NOT_FOUND);
    }

    public Result<TeamSnapshot> joinOpenTeam(UUID player, String teamName) {
        return audited(registry.teamByName(teamName), player, "join", teamName, "open",
                () -> joinOpenTeamInternal(player, teamName));
    }

    private Result<TeamSnapshot> joinOpenTeamInternal(UUID player, String teamName) {
        if (registry.teamOf(player) != null) {
            return err(TeamErrorCodes.ALREADY_IN_TEAM);
        }
        TeamRecord team = registry.teamByName(teamName);
        if (team == null) {
            return err(TeamErrorCodes.TEAM_NOT_FOUND);
        }
        if (team.joinMode() != TeamJoinMode.OPEN) {
            return err(TeamErrorCodes.MODE_FORBIDDEN);
        }
        if (!Limits.allows(effectiveLimit(team), team.size())) {
            return err(TeamErrorCodes.TEAM_FULL);
        }
        joinInternal(team, player);
        return Result.ok(snapshot(team));
    }

    public Result<Void> leaveTeam(UUID player) {
        TeamRecord team = registry.teamOf(player);
        return audited(team, player, "leave", team == null ? "" : team.name(), "",
                () -> leaveTeamInternal(player));
    }

    private Result<Void> leaveTeamInternal(UUID player) {
        TeamRecord team = registry.teamOf(player);
        if (team == null) {
            return err(TeamErrorCodes.NOT_IN_TEAM);
        }
        leaveInternal(team, player, true);
        return Result.ok(null);
    }

    public Result<Void> kick(UUID caller, UUID target) {
        return audited(registry.teamOf(caller), caller, "kick", nameOf(target), "",
                () -> kickInternal(caller, target));
    }

    private Result<Void> kickInternal(UUID caller, UUID target) {
        TeamRecord team = registry.teamOf(caller);
        if (team == null) {
            return err(TeamErrorCodes.NOT_IN_TEAM);
        }
        if (!canAct(team, caller, RoleMatrix.ACTION_KICK)) {
            return err(TeamErrorCodes.NOT_LEADER);
        }
        if (caller.equals(target)) {
            return err(TeamErrorCodes.TARGET_IS_SELF);
        }
        if (!team.contains(target)) {
            return err(TeamErrorCodes.TARGET_NOT_TEAMMATE);
        }
        if (team.isLeader(target)) {
            return err(TeamErrorCodes.NOT_LEADER);
        }
        if (!RoleMatrix.canManage(roleOfMember(team, caller), roleOfMember(team, target))) {
            return err(TeamErrorCodes.ROLE_DENIED);
        }
        team.removeMember(target);
        registry.unbind(target, team.id());
        team.bumpVersion();
        registry.clearInvitesFor(target, TeamInvite.Type.INVITE);
        requestSave();
        callEvent(new TeamKickEvent(team.id(), caller, target, team.size()));
        fireChanged(team);
        msg(target, "team.kicked_self", Map.of("team", team.name()));
        broadcastTeam(team, "team.kick_notify", Map.of("player", nameOf(target)), target);
        return Result.ok(null);
    }

    public Result<TeamSnapshot> transferLeadership(UUID caller, UUID target) {
        return audited(registry.teamOf(caller), caller, "transfer", nameOf(target), "",
                () -> transferLeadershipInternal(caller, target));
    }

    private Result<TeamSnapshot> transferLeadershipInternal(UUID caller, UUID target) {
        TeamRecord team = registry.teamOf(caller);
        if (team == null) {
            return err(TeamErrorCodes.NOT_IN_TEAM);
        }
        if (!canAct(team, caller, RoleMatrix.ACTION_TRANSFER)) {
            return err(TeamErrorCodes.NOT_LEADER);
        }
        if (caller.equals(target)) {
            return err(TeamErrorCodes.TARGET_IS_SELF);
        }
        if (!team.contains(target)) {
            return err(TeamErrorCodes.TARGET_NOT_TEAMMATE);
        }
        transferInternal(team, caller, target, false);
        return Result.ok(snapshot(team));
    }

    public Result<Void> disband(UUID caller, boolean confirmed) {
        TeamRecord team = registry.teamOf(caller);
        return audited(team, caller, "disband", team == null ? "" : team.name(), "",
                () -> disbandInternal(caller, confirmed));
    }

    private Result<Void> disbandInternal(UUID caller, boolean confirmed) {
        TeamRecord team = registry.teamOf(caller);
        if (team == null) {
            return err(TeamErrorCodes.NOT_IN_TEAM);
        }
        if (!canAct(team, caller, RoleMatrix.ACTION_DISBAND)) {
            return err(TeamErrorCodes.NOT_LEADER);
        }
        if (!confirmed) {
            return err(TeamErrorCodes.CONFIRM_REQUIRED);
        }
        disbandInternal(team, "team.disband_self", "team.disband_notify");
        return Result.ok(null);
    }

    public Result<Void> adminDisband(UUID operator, String teamName) {
        TeamRecord team = registry.teamByName(teamName);
        return audited(team, operator, "admin_disband", teamName, "",
                () -> adminDisbandInternal(teamName));
    }

    private Result<Void> adminDisbandInternal(String teamName) {
        TeamRecord team = registry.teamByName(teamName);
        if (team == null) {
            return err(TeamErrorCodes.TEAM_NOT_FOUND);
        }
        disbandInternal(team, "team.disband_self", "team.disband_notify_admin");
        return Result.ok(null);
    }

    public Result<Void> setJoinMode(UUID caller, TeamJoinMode mode) {
        TeamRecord team = registry.teamOf(caller);
        return audited(team, caller, "join_mode", team == null ? "" : team.name(),
                mode == null ? "" : mode.id(),
                () -> setJoinModeInternal(caller, mode));
    }

    private Result<Void> setJoinModeInternal(UUID caller, TeamJoinMode mode) {
        TeamRecord team = registry.teamOf(caller);
        if (team == null) {
            return err(TeamErrorCodes.NOT_IN_TEAM);
        }
        if (!canAct(team, caller, RoleMatrix.ACTION_SETTINGS)) {
            return err(TeamErrorCodes.NOT_LEADER);
        }
        if (mode == null) {
            return err(TeamErrorCodes.MODE_FORBIDDEN);
        }
        team.setJoinMode(mode);
        team.bumpVersion();
        requestSave();
        fireChanged(team);
        broadcastTeam(team, "team.settings_changed", Map.of("key", "join_mode", "value", mode.id()), null);
        return Result.ok(null);
    }

    public Result<Void> setInvitePermission(UUID caller, boolean allMembers) {
        TeamRecord team = registry.teamOf(caller);
        return audited(team, caller, "invite_permission", team == null ? "" : team.name(),
                allMembers ? "all" : "leader",
                () -> setInvitePermissionInternal(caller, allMembers));
    }

    private Result<Void> setInvitePermissionInternal(UUID caller, boolean allMembers) {
        TeamRecord team = registry.teamOf(caller);
        if (team == null) {
            return err(TeamErrorCodes.NOT_IN_TEAM);
        }
        if (!canAct(team, caller, RoleMatrix.ACTION_SETTINGS)) {
            return err(TeamErrorCodes.NOT_LEADER);
        }
        team.setInviteAll(allMembers);
        team.bumpVersion();
        requestSave();
        fireChanged(team);
        broadcastTeam(team, "team.settings_changed",
                Map.of("key", "invite_permission", "value", allMembers ? "all" : "leader"), null);
        return Result.ok(null);
    }

    public Result<Void> setTeleportPermission(UUID caller, boolean allMembers) {
        TeamRecord team = registry.teamOf(caller);
        return audited(team, caller, "teleport_permission", team == null ? "" : team.name(),
                allMembers ? "all" : "leader",
                () -> setTeleportPermissionInternal(caller, allMembers));
    }

    private Result<Void> setTeleportPermissionInternal(UUID caller, boolean allMembers) {
        TeamRecord team = registry.teamOf(caller);
        if (team == null) {
            return err(TeamErrorCodes.NOT_IN_TEAM);
        }
        if (!canAct(team, caller, RoleMatrix.ACTION_SETTINGS)) {
            return err(TeamErrorCodes.NOT_LEADER);
        }
        team.setTeleportAll(allMembers);
        team.bumpVersion();
        requestSave();
        fireChanged(team);
        broadcastTeam(team, "team.settings_changed",
                Map.of("key", "teleport_permission", "value", allMembers ? "all" : "leader"), null);
        return Result.ok(null);
    }

    public Result<TeamSnapshot> forceAddMember(UUID teamId, UUID player, String playerName) {
        return audited(registry.team(teamId), null, "force_add_member", playerName, "",
                () -> forceAddMemberInternal(teamId, player, playerName));
    }

    private Result<TeamSnapshot> forceAddMemberInternal(UUID teamId, UUID player, String playerName) {
        TeamRecord team = registry.team(teamId);
        if (team == null) {
            return err(TeamErrorCodes.TEAM_NOT_FOUND);
        }
        if (team.contains(player)) {
            return Result.ok(snapshot(team));
        }
        TeamRecord current = registry.teamOf(player);
        if (current != null) {
            return err(TeamErrorCodes.ALREADY_IN_TEAM);
        }
        if (!Limits.allows(effectiveLimit(team), team.size())) {
            return err(TeamErrorCodes.TEAM_FULL);
        }
        joinInternal(team, player, playerName);
        return Result.ok(snapshot(team));
    }

    public Result<List<UUID>> forceDisband(UUID teamId) {
        TeamRecord team = registry.team(teamId);
        return audited(team, null, "force_disband", team == null ? String.valueOf(teamId) : team.name(), "",
                () -> forceDisbandInternal(teamId));
    }

    private Result<List<UUID>> forceDisbandInternal(UUID teamId) {
        TeamRecord team = registry.team(teamId);
        if (team == null) {
            return err(TeamErrorCodes.TEAM_NOT_FOUND);
        }
        List<UUID> members = memberIds(team);
        disbandInternal(team, "team.disband_self", "team.disband_notify_admin");
        return Result.ok(members);
    }

    public Result<Void> addContribution(UUID player, long amount) {
        TeamRecord team = registry.teamOf(player);
        if (team == null) {
            return err(TeamErrorCodes.NOT_IN_TEAM);
        }
        if (amount == 0L) {
            return err(TeamErrorCodes.INVALID_AMOUNT);
        }
        applyContribution(team, player, amount);
        return Result.ok(null);
    }

    public void applyKillContribution(UUID killer) {
        AppConfig.ContributionSection contribution = config.get().contribution();
        if (!contribution.enabled() || contribution.mobKill() == 0L) {
            return;
        }
        TeamRecord team = registry.teamOf(killer);
        if (team != null) {
            applyContribution(team, killer, contribution.mobKill());
        }
    }

    private void applyContribution(TeamRecord team, UUID player, long amount) {
        TeamMember member = team.member(player);
        if (member == null) {
            return;
        }
        team.addMember(member.withContribution(Math.max(0L, member.contribution() + amount)));
        team.bumpVersion();
        requestSave();
        debug.log("team", player, "contribution_added", Map.of("team", team.name(), "player", nameOf(player),
                "amount", String.valueOf(amount)));
        fireChanged(team);
    }

    public void handleQuit(UUID player) {
        TeamRecord team = registry.teamOf(player);
        if (team == null) {
            return;
        }
        String operatorName = nameOf(player);
        if (team.isLeader(player)) {
            UUID successor = successorOf(team, player);
            if (successor != null) {
                transferInternal(team, player, successor, true);
                audit.record(team.id(), player, operatorName, "transfer", nameOf(successor), "auto", "ok");
            }
        }
        if (config.get().team().offlineLeave()) {
            leaveInternal(team, player, false);
            audit.record(team.id(), player, operatorName, "leave", team.name(), "offline", "ok");
        }
    }

    public void expireSweep() {
        long now = System.currentTimeMillis();
        List<TeamInvite> expired = registry.expireInvites(now);
        for (TeamInvite invite : expired) {
            msg(invite.to(), "invite.expired", Map.of("team", nameOfTeam(invite.teamId())));
        }
        if (!expired.isEmpty()) {
            requestSave();
        }
    }

    private void joinInternal(TeamRecord team, UUID player) {
        joinInternal(team, player, nameOf(player));
    }

    private void joinInternal(TeamRecord team, UUID player, String name) {
        long now = System.currentTimeMillis();
        team.addMember(new TeamMember(player, name, config.get().team().roles().memberId(), now));
        team.bumpVersion();
        registry.bind(player, team.id());
        registry.clearInvitesFor(player, TeamInvite.Type.INVITE);
        registry.clearInvitesFor(player, TeamInvite.Type.APPLY);
        requestSave();
        debug.log("team", player, "member_joined", Map.of("team", team.name(), "player", name));
        callEvent(new TeamJoinEvent(team.id(), player, team.size()));
        fireChanged(team);
        msg(player, "team.join_self", Map.of("team", team.name()));
        broadcastTeam(team, "team.join_notify", Map.of("player", name), player);
    }

    private void leaveInternal(TeamRecord team, UUID player, boolean announce) {
        boolean wasLeader = team.isLeader(player);
        team.removeMember(player);
        debug.log("team", player, "member_left", Map.of("team", team.name(), "player", nameOf(player),
                "announce", String.valueOf(announce)));
        registry.unbind(player, team.id());
        team.bumpVersion();
        if (team.size() == 0) {
            audit.record(team.id(), player, nameOf(player), "disband", team.name(), "auto", "ok");
            disbandInternal(team, "team.disband_self", "team.disband_notify");
            return;
        }
        if (wasLeader) {
            UUID successor = successorOf(team, player);
            if (successor != null) {
                transferInternal(team, player, successor, true);
            }
        }
        requestSave();
        callEvent(new TeamLeaveEvent(team.id(), player, team.size()));
        fireChanged(team);
        if (announce) {
            msg(player, "team.leave_self", Map.of("team", team.name()));
        }
        broadcastTeam(team, "team.leave_notify", Map.of("player", nameOf(player)), player);
    }

    private void transferInternal(TeamRecord team, UUID oldLeader, UUID newLeader, boolean automatic) {
        String memberRole = config.get().team().roles().memberId();
        String leaderRole = config.get().team().roles().leaderId();
        TeamMember oldMember = team.member(oldLeader);
        TeamMember newMember = team.member(newLeader);
        if (oldMember != null) {
            team.addMember(oldMember.withRole(memberRole));
        }
        if (newMember != null) {
            team.addMember(newMember.withRole(leaderRole));
        }
        team.setLeaderId(newLeader);
        team.bumpVersion();
        effectiveLimit(team);
        requestSave();
        debug.log("team", newLeader, "leader_transferred", Map.of("team", team.name(),
                "from", nameOf(oldLeader), "to", nameOf(newLeader), "automatic", String.valueOf(automatic)));
        callEvent(new TeamTransferEvent(team.id(), oldLeader, newLeader));
        fireChanged(team);
        if (!automatic) {
            msg(oldLeader, "team.transfer_done", Map.of("target", nameOf(newLeader)));
            msg(newLeader, "team.transfer_self", Map.of("team", team.name()));
            broadcastTeam(team, "team.transfer_notify", Map.of("player", nameOf(newLeader)), newLeader);
        }
    }

    private void disbandInternal(TeamRecord team, String selfKey, String notifyKey) {
        List<UUID> members = memberIds(team);
        registry.unregister(team.id());
        requestSave();
        debug.log("team", (UUID) null, "team_disbanded", Map.of("team", team.name(), "trigger", selfKey));
        callEvent(new TeamDisbandEvent(team.id(), members));
        Map<String, Object> args = Map.of("team", team.name());
        for (UUID member : members) {
            msg(member, selfKey, args);
        }
        broadcastName(notifyKey, Map.of("team", team.name()), members);
    }

    private UUID successorOf(TeamRecord team, UUID excluding) {
        List<TeamMember> candidates = new ArrayList<>();
        for (TeamMember member : team.members()) {
            if (!member.playerId().equals(excluding)) {
                candidates.add(member);
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        candidates.sort(Comparator.comparingLong(TeamMember::joinedAt).reversed());
        for (TeamMember candidate : candidates) {
            if (isOnline(candidate.playerId())) {
                return candidate.playerId();
            }
        }
        return candidates.get(0).playerId();
    }

    private TeamInvite selectInvite(UUID player, UUID inviter, TeamInvite.Type type, long now) {
        List<TeamInvite> pending = registry.pendingInvitesFor(player, type);
        for (TeamInvite invite : pending) {
            if (inviter != null && !invite.from().equals(inviter)) {
                continue;
            }
            if (invite.isExpired(now)) {
                registry.removeInvite(invite.id());
                continue;
            }
            return invite;
        }
        return null;
    }

    private int effectiveLimit(TeamRecord team) {
        int limit = effectiveLimit(config.get(), team.leaderId());
        team.setMaxMembers(limit);
        return limit;
    }

    private int effectiveLimit(AppConfig cfg, UUID leader) {
        return Limits.resolve(cfg.team().maxMembers(), permissionLimitOf(leader));
    }

    private int permissionLimitOf(UUID player) {
        Player online = Bukkit.getPlayer(player);
        if (online == null) {
            return Limits.ABSENT;
        }
        int best = Limits.ABSENT;
        for (int candidate = 0; candidate <= 64; candidate++) {
            String node = "emakiteam.limit." + candidate;
            if (online.isPermissionSet(node) && online.hasPermission(node)) {
                if (candidate == Limits.UNLIMITED) {
                    return Limits.UNLIMITED;
                }
                best = best == Limits.ABSENT ? candidate : Math.max(best, candidate);
            }
        }
        return best;
    }

    private boolean conditionPasses(Object conditions, Player player) {
        if (conditions == null) {
            return true;
        }
        if (conditions instanceof List<?> list && list.isEmpty()) {
            return true;
        }
        Function<String, String> replacer = placeholderReplacer(player);
        return ConditionEvaluator.evaluate(conditions, "all", 0, replacer, true,
                player == null ? ConditionContext.EMPTY : ConditionContext.of(player));
    }

    private Function<String, String> placeholderReplacer(Player player) {
        return text -> {
            if (player == null || text == null || text.indexOf('%') < 0) {
                return text;
            }
            if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
                return me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, text);
            }
            return text;
        };
    }

    public void requestSave() {
        dirty = true;
        int throttle = config.get().storage().saveThrottleSeconds();
        if (throttle <= 0) {
            scheduling.runAsync(plugin, this::flushSave);
            return;
        }
        if (saveScheduled.compareAndSet(false, true)) {
            scheduling.runAsyncLater(plugin, this::flushSave, throttle, TimeUnit.SECONDS);
        }
    }

    public boolean flushSave() {
        saveScheduled.set(false);
        if (!dirty) {
            return true;
        }
        dirty = false;
        boolean saved = store.saveAll(registry);
        debug.log("team", (UUID) null, "store_saved", Map.of("backend", store.backendId(),
                "teams", String.valueOf(registry.teams().size()), "saved", String.valueOf(saved)));
        if (!saved) {
            messages.warning(LogTag.PERSISTENCE, "console.save_failed", Map.of("backend", store.backendId()));
        }
        return saved;
    }

    private List<UUID> memberIds(TeamRecord team) {
        List<UUID> ids = new ArrayList<>(team.size());
        for (TeamMember member : team.members()) {
            ids.add(member.playerId());
        }
        return ids;
    }

    private String nameOf(UUID playerId) {
        TeamRecord team = registry.teamOf(playerId);
        if (team != null) {
            TeamMember member = team.member(playerId);
            if (member != null) {
                return member.name();
            }
        }
        Player online = Bukkit.getPlayer(playerId);
        if (online != null) {
            return online.getName();
        }
        return String.valueOf(playerId);
    }

    private String nameOfTeam(UUID teamId) {
        TeamRecord team = registry.team(teamId);
        return team == null ? "" : team.name();
    }

    private void msg(UUID player, String key, Map<String, Object> args) {
        Player online = Bukkit.getPlayer(player);
        if (online != null) {
            messages.send(online, key, args);
        }
    }

    private void broadcastTeam(TeamRecord team, String key, Map<String, Object> args, UUID exclude) {
        for (TeamMember member : team.members()) {
            if (!member.playerId().equals(exclude)) {
                msg(member.playerId(), key, args);
            }
        }
    }

    private void broadcastName(String key, Map<String, Object> args, List<UUID> targets) {
        for (UUID target : targets) {
            msg(target, key, args);
        }
    }

    private void callEvent(Event event) {
        Bukkit.getPluginManager().callEvent(event);
    }

    private <T> Result<T> audited(TeamRecord team, UUID operator, String action, String target, String detail,
            Supplier<Result<T>> op) {
        String operatorName = operator == null ? "" : nameOf(operator);
        debug.log("team", operator, "operation", Map.of(
                "action", action,
                "player", operatorName,
                "target", target == null ? "" : target));
        Result<T> result = operator != null && !gate.canWrite(operator)
                ? err(TeamErrorCodes.LEASE_UNAVAILABLE) : op.get();
        audit.record(team == null ? null : team.id(), operator, operatorName, action, target, detail,
                result.isSuccess() ? "ok" : result.code());
        debug.log("team", operator, "operation_result", Map.of(
                "action", action,
                "player", operatorName,
                "result", result.isSuccess() ? "ok" : result.code()));
        return result;
    }

    private <T> Result<T> err(String code) {
        return Result.err(code, "errors." + code.toLowerCase(Locale.ROOT));
    }
}
