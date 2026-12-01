package emaki.jiuwu.craft.dungeon.match;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.execution.ExecutionDispatcher;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.dungeon.config.AppConfig;
import emaki.jiuwu.craft.dungeon.team.TeamAccess;
import emaki.jiuwu.craft.dungeon.world.TemplateRepository;
import emaki.jiuwu.craft.team.api.EmakiTeamApi;
import emaki.jiuwu.craft.team.api.Result;
import emaki.jiuwu.craft.team.api.TeamApi;
import emaki.jiuwu.craft.team.api.TeamMemberView;
import emaki.jiuwu.craft.team.api.TeamSnapshot;

public final class MatchmakingService {

    private static final long TICK_PERIOD = 100L;
    private static final String DEFAULT_DIFFICULTY = "normal";

    private final Plugin plugin;
    private final ExecutionDispatcher dispatcher;
    private final MessageService messages;
    private final TemplateRepository templates;
    private final Supplier<AppConfig> config;
    private final Map<String, QueueBucket> queues = new ConcurrentHashMap<>();
    private final Map<UUID, Queued> queuedPlayers = new ConcurrentHashMap<>();
    private final ReentrantLock mergeLock = new ReentrantLock();
    private TaskToken tickTask = TaskToken.UNAVAILABLE;

    public MatchmakingService(Plugin plugin, ExecutionDispatcher dispatcher,
            MessageService messages, TemplateRepository templates, Supplier<AppConfig> config) {
        this.plugin = plugin;
        this.dispatcher = dispatcher;
        this.messages = messages;
        this.templates = templates;
        this.config = config;
    }

    public void start() {
        tickTask = dispatcher.runGlobalTimer(plugin, this::tick, TICK_PERIOD, TICK_PERIOD);
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
        }
        queues.clear();
        queuedPlayers.clear();
    }

    public void queue(Player player, String dungeonId, String difficulty) {
        if (!enabled()) {
            messages.send(player, "match.disabled", Map.of());
            return;
        }
        if (!EmakiTeamApi.available()) {
            messages.send(player, "match.team_unavailable", Map.of());
            return;
        }
        if (!templates.discoverDungeons().contains(dungeonId)) {
            messages.send(player, "match.dungeon_missing", Map.of("dungeon", dungeonId));
            return;
        }
        if (queuedPlayers.containsKey(player.getUniqueId())) {
            messages.send(player, "match.queue_already", Map.of());
            return;
        }
        String resolved = difficulty == null || difficulty.isBlank()
                ? DEFAULT_DIFFICULTY : difficulty.trim();
        String key = keyOf(dungeonId, resolved);
        queuedPlayers.put(player.getUniqueId(), new Queued(key, System.currentTimeMillis()));
        queues.computeIfAbsent(key, ignored -> new QueueBucket(dungeonId, resolved, new LinkedHashSet<>()))
                .members().add(player.getUniqueId());
        messages.send(player, "match.queued", Map.of(
                "dungeon", dungeonId, "difficulty", resolved,
                "target", String.valueOf(targetSize())));
        QueueBucket bucket = queues.get(key);
        if (bucket != null) {
            tryMatch(key, bucket);
        }
    }

    public void leaveQueue(Player player) {
        Queued queued = queuedPlayers.remove(player.getUniqueId());
        if (queued == null) {
            messages.send(player, "match.queue_none", Map.of());
            return;
        }
        removeFromBucket(player.getUniqueId(), queued.key());
        messages.send(player, "match.queue_left", Map.of());
    }

    private void tick() {
        List<UUID> stale = new ArrayList<>();
        for (UUID memberId : queuedPlayers.keySet()) {
            if (Bukkit.getPlayer(memberId) == null) {
                stale.add(memberId);
            }
        }
        for (UUID memberId : stale) {
            Queued queued = queuedPlayers.remove(memberId);
            if (queued != null) {
                removeFromBucket(memberId, queued.key());
            }
        }
        for (Map.Entry<String, QueueBucket> entry : queues.entrySet()) {
            tryMatch(entry.getKey(), entry.getValue());
        }
    }

    private void removeFromBucket(UUID memberId, String key) {
        QueueBucket bucket = queues.get(key);
        if (bucket != null) {
            bucket.members().remove(memberId);
            if (bucket.members().isEmpty()) {
                queues.remove(key);
            }
        }
    }

    private void tryMatch(String key, QueueBucket bucket) {
        LinkedHashSet<UUID> members = bucket.members();
        int target = targetSize();
        List<UUID> batch = new ArrayList<>();
        for (UUID memberId : List.copyOf(members)) {
            if (Bukkit.getPlayer(memberId) == null || !queuedPlayers.containsKey(memberId)) {
                members.remove(memberId);
                queuedPlayers.remove(memberId);
                continue;
            }
            batch.add(memberId);
            if (batch.size() >= target) {
                break;
            }
        }
        if (batch.size() < target) {
            if (members.isEmpty()) {
                queues.remove(key);
            }
            return;
        }
        mergeBatch(bucket.dungeonId(), bucket.difficulty(), batch);
    }

    private void mergeBatch(String dungeonId, String difficulty, List<UUID> batch) {
        if (!mergeLock.tryLock()) {
            return;
        }
        try {
            TeamApi teams = EmakiTeamApi.bridge();
            if (teams == null) {
                return;
            }
            Map<UUID, TeamSnapshot> teamSnapshots = new LinkedHashMap<>();
            Map<UUID, List<UUID>> batchByTeam = new LinkedHashMap<>();
            List<UUID> soloIds = new ArrayList<>();
            for (UUID playerId : batch) {
                TeamSnapshot team = TeamAccess.of(playerId);
                if (team.isEmpty()) {
                    soloIds.add(playerId);
                    continue;
                }
                teamSnapshots.putIfAbsent(team.teamId(), team);
                batchByTeam.computeIfAbsent(team.teamId(), ignored -> new ArrayList<>()).add(playerId);
            }
            List<UUID> teamOrder = new ArrayList<>(teamSnapshots.keySet());
            teamOrder.sort((left, right) -> {
                int byWait = Long.compare(
                        teamWaitAt(batchByTeam.get(right)), teamWaitAt(batchByTeam.get(left)));
                if (byWait != 0) {
                    return byWait;
                }
                int byJoin = Long.compare(
                        teamJoinAt(teamSnapshots.get(left)), teamJoinAt(teamSnapshots.get(right)));
                if (byJoin != 0) {
                    return byJoin;
                }
                return left.toString().compareTo(right.toString());
            });
            soloIds.sort(Comparator.comparingLong(this::queuedAt));

            TeamSnapshot leaderTeam;
            UUID leaderTeamId;
            int cursor;
            List<UUID> restSolos;
            if (!teamOrder.isEmpty()) {
                leaderTeamId = teamOrder.get(0);
                leaderTeam = teamSnapshots.get(leaderTeamId);
                cursor = 1;
                restSolos = soloIds;
            } else {
                if (soloIds.isEmpty()) {
                    return;
                }
                UUID leaderId = soloIds.get(0);
                Player leader = Bukkit.getPlayer(leaderId);
                Result<TeamSnapshot> created = TeamAccess.createTeam(leaderId,
                        leader == null ? String.valueOf(leaderId) : leader.getName());
                if (!created.isSuccess()) {
                    notifyBatch(batch, "match.merge_failed", Map.of("code", String.valueOf(created.code())));
                    return;
                }
                leaderTeam = created.value();
                leaderTeamId = leaderTeam.teamId();
                cursor = 0;
                restSolos = soloIds.subList(1, soloIds.size());
            }

            int cap = leaderTeam.maxMembers() > 0 ? leaderTeam.maxMembers() : Integer.MAX_VALUE;
            int total = leaderTeam.members().size();
            List<UUID> absorbedTeams = new ArrayList<>();
            List<UUID> absorbedSolos = new ArrayList<>();
            Set<UUID> droppedBatch = new HashSet<>();
            boolean dropping = false;
            for (int index = cursor; index < teamOrder.size(); index++) {
                UUID teamId = teamOrder.get(index);
                TeamSnapshot team = teamSnapshots.get(teamId);
                int size = team.members().size();
                if (!dropping && total + size <= cap) {
                    total += size;
                    absorbedTeams.add(teamId);
                } else {
                    dropping = true;
                    droppedBatch.addAll(batchByTeam.get(teamId));
                }
            }
            for (UUID soloId : restSolos) {
                if (!dropping && total + 1 <= cap) {
                    total += 1;
                    absorbedSolos.add(soloId);
                } else {
                    dropping = true;
                    droppedBatch.add(soloId);
                }
            }

            boolean partial = false;
            for (UUID teamId : absorbedTeams) {
                TeamSnapshot team = teamSnapshots.get(teamId);
                Result<List<UUID>> disbanded = teams.forceDisband(teamId);
                if (!disbanded.isSuccess()) {
                    partial = true;
                    break;
                }
                for (UUID memberId : disbanded.value()) {
                    Result<TeamSnapshot> added = teams.forceAddMember(leaderTeamId, memberId,
                            TeamAccess.nameOf(team, memberId));
                    if (!added.isSuccess()) {
                        partial = true;
                        break;
                    }
                }
                if (partial) {
                    break;
                }
            }
            if (!partial) {
                for (UUID soloId : absorbedSolos) {
                    Player solo = Bukkit.getPlayer(soloId);
                    Result<TeamSnapshot> added = teams.forceAddMember(leaderTeamId, soloId,
                            solo == null ? String.valueOf(soloId) : solo.getName());
                    if (!added.isSuccess()) {
                        partial = true;
                        break;
                    }
                }
            }

            int finalSize = TeamAccess.byId(leaderTeamId).members().size();
            List<UUID> unlanded = new ArrayList<>();
            for (UUID playerId : batch) {
                TeamSnapshot now = TeamAccess.of(playerId);
                if (!now.isEmpty() && leaderTeamId.equals(now.teamId())) {
                    removeFromQueue(playerId);
                    Player online = Bukkit.getPlayer(playerId);
                    if (online != null) {
                        messages.send(online, "match.matched", Map.of(
                                "dungeon", dungeonId, "difficulty", difficulty,
                                "size", String.valueOf(finalSize)));
                    }
                } else if (!droppedBatch.contains(playerId)) {
                    unlanded.add(playerId);
                }
            }
            if (!unlanded.isEmpty()) {
                notifyBatch(unlanded, "match.merge_partial", Map.of());
            }
            if (!droppedBatch.isEmpty()) {
                notifyBatch(droppedBatch, "match.merge_dropped", Map.of("dungeon", dungeonId));
            }
        } finally {
            mergeLock.unlock();
        }
    }

    private void removeFromQueue(UUID playerId) {
        Queued queued = queuedPlayers.remove(playerId);
        if (queued != null) {
            removeFromBucket(playerId, queued.key());
        }
    }

    private void notifyBatch(Collection<UUID> players, String key, Map<String, ?> replacements) {
        for (UUID playerId : players) {
            Player online = Bukkit.getPlayer(playerId);
            if (online != null) {
                messages.send(online, key, replacements);
            }
        }
    }

    private long queuedAt(UUID playerId) {
        Queued queued = queuedPlayers.get(playerId);
        return queued == null ? 0L : queued.queuedAt();
    }

    private long teamWaitAt(List<UUID> batchMembers) {
        long waitAt = Long.MAX_VALUE;
        for (UUID memberId : batchMembers) {
            waitAt = Math.min(waitAt, queuedAt(memberId));
        }
        return waitAt;
    }

    private static long teamJoinAt(TeamSnapshot team) {
        long joinAt = Long.MAX_VALUE;
        for (TeamMemberView member : team.members()) {
            joinAt = Math.min(joinAt, member.joinedAt());
        }
        return joinAt;
    }

    private static String keyOf(String dungeonId, String difficulty) {
        return dungeonId + "@" + difficulty;
    }

    private boolean enabled() {
        AppConfig current = config.get();
        return current != null && current.matchmakingEnabled();
    }

    private int targetSize() {
        AppConfig current = config.get();
        int max = current == null ? 4 : current.partyMaxSize();
        int configured = current == null ? 4 : current.matchmakingTargetSize();
        if (configured < 2) {
            configured = max;
        }
        return Math.max(2, Math.min(configured, Math.max(2, max)));
    }

    private record Queued(String key, long queuedAt) {
    }

    private record QueueBucket(String dungeonId, String difficulty, LinkedHashSet<UUID> members) {
    }
}
