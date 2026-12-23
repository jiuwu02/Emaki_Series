package emaki.jiuwu.craft.team.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.team.api.Result;
import emaki.jiuwu.craft.team.audit.AuditService;
import emaki.jiuwu.craft.team.api.TeamErrorCodes;
import emaki.jiuwu.craft.team.api.TeleportDirection;
import emaki.jiuwu.craft.team.api.TeleportRequestState;
import emaki.jiuwu.craft.team.api.TeleportRequestView;
import emaki.jiuwu.craft.team.api.event.TeamTeleportRequestEvent;
import emaki.jiuwu.craft.team.config.AppConfig;
import emaki.jiuwu.craft.team.domain.TeamMember;
import emaki.jiuwu.craft.team.domain.TeamRecord;
import emaki.jiuwu.craft.team.registry.TeamRegistry;

public final class TeleportService {

    private final Plugin plugin;
    private final TeamRegistry registry;
    private final Supplier<AppConfig> config;
    private final MessageAccess messages;
    private final EmakiScheduling scheduling;
    private final AuditService audit;
    private final DebugLoggerAccess debug;

    private final Map<UUID, Request> requests = new ConcurrentHashMap<>();
    private final Map<UUID, Set<UUID>> requestsByReceiver = new ConcurrentHashMap<>();
    private final Map<UUID, Set<UUID>> requestsBySender = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldownUntil = new ConcurrentHashMap<>();
    private final Map<UUID, Warmup> warmups = new ConcurrentHashMap<>();

    public TeleportService(Plugin plugin, TeamRegistry registry, Supplier<AppConfig> config,
            MessageAccess messages, EmakiScheduling scheduling, AuditService audit, DebugLoggerAccess debug) {
        this.plugin = plugin;
        this.registry = registry;
        this.config = config;
        this.messages = messages;
        this.scheduling = scheduling;
        this.audit = audit;
        this.debug = debug;
    }

    public Result<TeleportRequestView> requestTo(UUID from, UUID target) {
        return audited(registry.teamOf(from), from, "tp_request", nameOf(target), "",
                () -> requestToInternal(from, target));
    }

    private Result<TeleportRequestView> requestToInternal(UUID from, UUID target) {
        AppConfig.TeleportSection section = config.get().tpa();
        if (!section.enabled()) {
            return err(TeamErrorCodes.TELEPORT_DISABLED);
        }
        if (from.equals(target)) {
            return err(TeamErrorCodes.TARGET_IS_SELF);
        }
        TeamRecord team = registry.teamOf(from);
        if (team == null) {
            return err(TeamErrorCodes.NOT_IN_TEAM);
        }
        if (!team.contains(target)) {
            return err(TeamErrorCodes.TARGET_NOT_TEAMMATE);
        }
        Player requester = Bukkit.getPlayer(from);
        Player receiver = Bukkit.getPlayer(target);
        if (requester == null) {
            return err(TeamErrorCodes.TARGET_OFFLINE);
        }
        if (receiver == null) {
            return err(TeamErrorCodes.TARGET_OFFLINE);
        }
        String worldError = checkWorlds(section, requester.getWorld().getName(), receiver.getWorld().getName());
        if (worldError != null) {
            return err(worldError);
        }
        String cooldownError = checkCooldown(from, section.cooldownSeconds());
        if (cooldownError != null) {
            return err(cooldownError);
        }
        Request request = new Request(UUID.randomUUID(), TeleportDirection.TO, from, target, null,
                section.requestTtlSeconds());
        if (!fireRequestEvent(request)) {
            clearCooldown(from);
            return err(TeamErrorCodes.REQUEST_DECLINED);
        }
        register(request);
        msg(from, "teleport.request_sent", Map.of("target", nameOf(target)));
        msg(target, "teleport.request_received", Map.of("player", nameOf(from)));
        return Result.ok(request.view());
    }

    public Result<List<TeleportRequestView>> requestHere(UUID from) {
        return audited(registry.teamOf(from), from, "tpahere_request", "", "",
                () -> requestHereInternal(from));
    }

    private Result<List<TeleportRequestView>> requestHereInternal(UUID from) {
        AppConfig.TeleportSection section = config.get().tpahere();
        if (!section.enabled()) {
            return err(TeamErrorCodes.TELEPORT_DISABLED);
        }
        TeamRecord team = registry.teamOf(from);
        if (team == null) {
            return err(TeamErrorCodes.NOT_IN_TEAM);
        }
        if (!team.isLeader(from) && !team.teleportAll()) {
            return err(TeamErrorCodes.ROLE_DENIED);
        }
        Player requester = Bukkit.getPlayer(from);
        if (requester == null) {
            return err(TeamErrorCodes.TARGET_OFFLINE);
        }
        List<UUID> targets = new ArrayList<>();
        for (TeamMember member : team.members()) {
            if (!member.playerId().equals(from) && Bukkit.getPlayer(member.playerId()) != null) {
                targets.add(member.playerId());
            }
        }
        if (targets.isEmpty()) {
            return err(TeamErrorCodes.NO_OTHER_ONLINE_MEMBER);
        }
        String cooldownError = checkCooldown(from, section.cooldownSeconds());
        if (cooldownError != null) {
            return err(cooldownError);
        }
        Location anchor = requester.getLocation().clone();
        List<TeleportRequestView> created = new ArrayList<>();
        int vetoed = 0;
        for (UUID target : targets) {
            Player receiver = Bukkit.getPlayer(target);
            if (receiver == null) {
                continue;
            }
            String worldError = checkWorlds(section, requester.getWorld().getName(), receiver.getWorld().getName());
            if (worldError != null) {
                msg(target, "teleport.world_blocked", Map.of());
                vetoed++;
                continue;
            }
            Request request = new Request(UUID.randomUUID(), TeleportDirection.HERE, from, target, anchor.clone(),
                    section.requestTtlSeconds());
            if (!fireRequestEvent(request)) {
                vetoed++;
                continue;
            }
            register(request);
            created.add(request.view());
            msg(target, "teleport.request_received", Map.of("player", nameOf(from)));
        }
        if (created.isEmpty()) {
            clearCooldown(from);
            return err(TeamErrorCodes.REQUEST_DECLINED);
        }
        Map<String, Object> args = Map.of("count", created.size(), "vetoed", vetoed);
        msg(from, "teleport.batch_invited", args);
        return Result.ok(List.copyOf(created));
    }

    public Result<TeleportRequestView> accept(UUID player, UUID requester) {
        return audited(registry.teamOf(player), player, "tp_accept", nameOf(requester), "",
                () -> acceptInternal(player, requester));
    }

    private Result<TeleportRequestView> acceptInternal(UUID player, UUID requester) {
        Request request = selectPending(player, requester);
        if (request == null) {
            return err(TeamErrorCodes.REQUEST_NOT_FOUND);
        }
        long now = System.currentTimeMillis();
        if (now >= request.expiresAt) {
            request.state = TeleportRequestState.EXPIRED;
            clearCooldown(request.from);
            return err(TeamErrorCodes.INVITE_EXPIRED);
        }
        if (!request.transition(TeleportRequestState.PENDING, TeleportRequestState.CONFIRMED)) {
            return err(TeamErrorCodes.REQUEST_FINISHED);
        }
        UUID traveler = request.direction == TeleportDirection.TO ? request.from : request.to;
        Player travelerPlayer = Bukkit.getPlayer(traveler);
        if (travelerPlayer == null) {
            request.state = TeleportRequestState.EXPIRED;
            clearCooldown(request.from);
            return err(TeamErrorCodes.TARGET_OFFLINE);
        }
        msg(request.from, "teleport.accepted", Map.of("player", nameOf(request.to)));
        int warmupSeconds = sectionOf(request.direction).warmupSeconds();
        if (warmupSeconds <= 0) {
            execute(request);
            return Result.ok(request.view());
        }
        msg(traveler, "teleport.warmup_started", Map.of("seconds", warmupSeconds));
        TaskToken token = scheduling.runGlobalLater(plugin, () -> {
            warmups.remove(traveler);
            execute(request);
        }, warmupSeconds * 20L);
        warmups.put(traveler, new Warmup(request.id, token));
        return Result.ok(request.view());
    }

    public Result<Void> reject(UUID player, UUID requester) {
        return audited(registry.teamOf(player), player, "tp_deny", nameOf(requester), "",
                () -> rejectInternal(player, requester));
    }

    private Result<Void> rejectInternal(UUID player, UUID requester) {
        Request request = selectPending(player, requester);
        if (request == null) {
            return err(TeamErrorCodes.REQUEST_NOT_FOUND);
        }
        if (!request.transition(TeleportRequestState.PENDING, TeleportRequestState.REJECTED)) {
            return err(TeamErrorCodes.REQUEST_FINISHED);
        }
        clearCooldown(request.from);
        msg(request.from, "teleport.denied", Map.of("player", nameOf(player)));
        msg(player, "teleport.denied_self", Map.of());
        return Result.ok(null);
    }

    public Result<Void> cancel(UUID requestId, UUID requester) {
        return audited(registry.teamOf(requester), requester, "tp_cancel", "", "",
                () -> cancelInternal(requestId, requester));
    }

    private Result<Void> cancelInternal(UUID requestId, UUID requester) {
        Request request = requests.get(requestId);
        if (request == null || !request.from.equals(requester)) {
            return err(TeamErrorCodes.REQUEST_NOT_FOUND);
        }
        if (!request.transition(TeleportRequestState.PENDING, TeleportRequestState.CANCELLED)) {
            return err(TeamErrorCodes.REQUEST_FINISHED);
        }
        clearCooldown(request.from);
        msg(request.to, "teleport.cancelled", Map.of("player", nameOf(requester)));
        return Result.ok(null);
    }

    public List<TeleportRequestView> pendingOf(UUID player) {
        long now = System.currentTimeMillis();
        List<TeleportRequestView> result = new ArrayList<>();
        Set<UUID> ids = requestsByReceiver.get(player);
        if (ids == null) {
            return List.of();
        }
        for (UUID id : ids) {
            Request request = requests.get(id);
            if (request != null && request.state == TeleportRequestState.PENDING && now < request.expiresAt) {
                result.add(request.view());
            }
        }
        return List.copyOf(result);
    }

    public List<TeleportRequestView> pendingFrom(UUID sender) {
        long now = System.currentTimeMillis();
        List<TeleportRequestView> result = new ArrayList<>();
        Set<UUID> ids = requestsBySender.get(sender);
        if (ids == null) {
            return List.of();
        }
        for (UUID id : ids) {
            Request request = requests.get(id);
            if (request != null && request.state == TeleportRequestState.PENDING && now < request.expiresAt) {
                result.add(request.view());
            }
        }
        return List.copyOf(result);
    }

    public boolean hasWarmup(UUID player) {
        return warmups.containsKey(player);
    }

    public void cancelWarmup(UUID player) {
        cancelWarmup(player, "teleport.warmup_cancelled");
    }

    public void cancelWarmup(UUID player, String messageKey) {
        Warmup warmup = warmups.remove(player);
        if (warmup == null) {
            return;
        }
        warmup.token.cancel();
        Request request = requests.get(warmup.requestId);
        if (request != null && request.transition(TeleportRequestState.CONFIRMED, TeleportRequestState.CANCELLED)) {
            clearCooldown(request.from);
        }
        debug.log("team", player, "teleport_warmup_cancelled", Map.of("player", nameOf(player),
                "reason", messageKey));
        msg(player, messageKey, Map.of());
    }

    public void expireSweep() {
        long now = System.currentTimeMillis();
        for (Request request : requests.values()) {
            if (request.state == TeleportRequestState.PENDING && now >= request.expiresAt) {
                request.state = TeleportRequestState.EXPIRED;
                clearCooldown(request.from);
                debug.log("team", request.from, "teleport_expired", Map.of("player", nameOf(request.from),
                        "type", request.direction.name()));
                msg(request.to, "teleport.expired", Map.of("player", nameOf(request.from)));
            }
        }
    }

    public void shutdown() {
        for (Warmup warmup : warmups.values()) {
            warmup.token.cancel();
        }
        warmups.clear();
    }

    private void execute(Request request) {
        UUID travelerId = request.direction == TeleportDirection.TO ? request.from : request.to;
        Player traveler = Bukkit.getPlayer(travelerId);
        if (traveler == null) {
            request.state = TeleportRequestState.EXPIRED;
            return;
        }
        Location destination;
        if (request.direction == TeleportDirection.TO) {
            Player target = Bukkit.getPlayer(request.to);
            if (target == null) {
                request.state = TeleportRequestState.EXPIRED;
                clearCooldown(request.from);
                msg(travelerId, "teleport.expired", Map.of("player", nameOf(request.to)));
                return;
            }
            destination = target.getLocation();
        } else {
            destination = request.destination;
            if (destination == null || destination.getWorld() == null) {
                request.state = TeleportRequestState.EXPIRED;
                return;
            }
        }
        if (!request.transition(TeleportRequestState.CONFIRMED, TeleportRequestState.EXECUTED)) {
            return;
        }
        Location finalDestination = destination.clone();
        debug.log("team", travelerId, "teleport_executed", Map.of("player", nameOf(travelerId),
                "type", request.direction.name()));
        scheduling.runForEntity(plugin, traveler, () -> {
            traveler.teleport(finalDestination);
            msg(travelerId, "teleport.done", Map.of());
        }, () -> request.state = TeleportRequestState.EXPIRED);
    }

    private Request selectPending(UUID player, UUID requester) {
        long now = System.currentTimeMillis();
        Set<UUID> ids = requestsByReceiver.get(player);
        if (ids == null) {
            return null;
        }
        for (UUID id : ids) {
            Request request = requests.get(id);
            if (request == null || request.state != TeleportRequestState.PENDING) {
                continue;
            }
            if (requester != null && !request.from.equals(requester)) {
                continue;
            }
            if (now >= request.expiresAt) {
                request.state = TeleportRequestState.EXPIRED;
                clearCooldown(request.from);
                continue;
            }
            return request;
        }
        return null;
    }

    private void register(Request request) {
        requests.put(request.id, request);
        requestsByReceiver.computeIfAbsent(request.to, key -> ConcurrentHashMap.newKeySet()).add(request.id);
        requestsBySender.computeIfAbsent(request.from, key -> ConcurrentHashMap.newKeySet()).add(request.id);
    }

    private boolean fireRequestEvent(Request request) {
        TeamTeleportRequestEvent event = new TeamTeleportRequestEvent(request.view());
        Bukkit.getPluginManager().callEvent(event);
        return !event.isCancelled();
    }

    private String checkWorlds(AppConfig.TeleportSection section, String fromWorld, String toWorld) {
        if (!section.allowCrossWorld() && !fromWorld.equals(toWorld)) {
            return TeamErrorCodes.CROSS_WORLD_DISABLED;
        }
        for (String blocked : section.blockedWorlds()) {
            if (blocked.equalsIgnoreCase(fromWorld) || blocked.equalsIgnoreCase(toWorld)) {
                return TeamErrorCodes.WORLD_BLOCKED;
            }
        }
        return null;
    }

    private String checkCooldown(UUID from, int cooldownSeconds) {
        Long until = cooldownUntil.get(from);
        long now = System.currentTimeMillis();
        if (until != null && now < until) {
            return TeamErrorCodes.TELEPORT_COOLDOWN;
        }
        cooldownUntil.put(from, now + TimeUnit.SECONDS.toMillis(cooldownSeconds));
        return null;
    }

    private void clearCooldown(UUID from) {
        cooldownUntil.remove(from);
    }

    private AppConfig.TeleportSection sectionOf(TeleportDirection direction) {
        return direction == TeleportDirection.TO ? config.get().tpa() : config.get().tpahere();
    }

    private String nameOf(UUID playerId) {
        if (playerId == null) {
            return "-";
        }
        Player player = Bukkit.getPlayer(playerId);
        return player == null ? String.valueOf(playerId) : player.getName();
    }

    private void msg(UUID player, String key, Map<String, Object> args) {
        Player online = Bukkit.getPlayer(player);
        if (online != null) {
            messages.send(online, key, args);
        }
    }

    private <T> Result<T> audited(TeamRecord team, UUID operator, String action, String target, String detail,
            Supplier<Result<T>> op) {
        String operatorName = operator == null ? "" : nameOf(operator);
        debug.log("team", operator, "operation", Map.of(
                "action", action,
                "player", operatorName,
                "target", target == null ? "" : target));
        Result<T> result = op.get();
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

    private record Warmup(UUID requestId, TaskToken token) {
    }

    private static final class Request {

        private final UUID id;
        private final TeleportDirection direction;
        private final UUID from;
        private final UUID to;
        private final long createdAt;
        private final long expiresAt;
        private final Location destination;
        private volatile TeleportRequestState state = TeleportRequestState.PENDING;

        private Request(UUID id, TeleportDirection direction, UUID from, UUID to, Location destination,
                int ttlSeconds) {
            this.id = id;
            this.direction = direction;
            this.from = from;
            this.to = to;
            this.createdAt = System.currentTimeMillis();
            this.expiresAt = createdAt + TimeUnit.SECONDS.toMillis(ttlSeconds);
            this.destination = destination;
        }

        private boolean transition(TeleportRequestState expected, TeleportRequestState next) {
            synchronized (this) {
                if (state != expected) {
                    return false;
                }
                state = next;
                return true;
            }
        }

        private TeleportRequestView view() {
            return new TeleportRequestView(id, direction, from, to, createdAt, expiresAt, state);
        }
    }
}
