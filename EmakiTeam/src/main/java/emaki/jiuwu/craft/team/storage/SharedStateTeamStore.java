package emaki.jiuwu.craft.team.storage;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.async.AsyncWaits;
import emaki.jiuwu.craft.corelib.api.data.SharedEntry;
import emaki.jiuwu.craft.corelib.api.data.SharedStateRepository;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.team.domain.TeamInvite;
import emaki.jiuwu.craft.team.domain.TeamRecord;
import emaki.jiuwu.craft.team.registry.TeamRegistry;

public final class SharedStateTeamStore implements TeamStore {

    private static final String TEAM_NAMESPACE = "emakiteam.team";
    private static final String INVITE_NAMESPACE = "emakiteam.invite";

    private final Plugin plugin;
    private final MessageAccess messages;
    private final SharedStateRepository shared;
    private final Map<UUID, Long> knownTeamVersions = new ConcurrentHashMap<>();
    private final Set<UUID> knownInvites = ConcurrentHashMap.newKeySet();

    public SharedStateTeamStore(Plugin plugin, MessageAccess messages, SharedStateRepository shared) {
        this.plugin = plugin;
        this.messages = messages;
        this.shared = shared;
    }

    @Override
    public String backendId() {
        return "database";
    }

    @Override
    public void loadInto(TeamRegistry registry) {
        loadRows(TEAM_NAMESPACE, registry, true);
        loadRows(INVITE_NAMESPACE, registry, false);
    }

    private void loadRows(String namespace, TeamRegistry registry, boolean teams) {
        CompletableFuture<List<SharedEntry>> rows = shared.list(namespace);
        Throwable failure = failureOf(rows);
        if (failure != null) {
            messages.warning(LogTag.PERSISTENCE, "console.load_error",
                    Map.of("backend", backendId(), "error", String.valueOf(failure)));
            return;
        }
        long now = System.currentTimeMillis();
        for (SharedEntry row : rows.getNow(List.of())) {
            YamlSection entry = YamlFiles.load(row.value());
            if (entry == null || entry.isEmpty()) {
                messages.warning(LogTag.PERSISTENCE, "console.record_isolated", Map.of("record", row.key()));
                continue;
            }
            if (teams) {
                TeamRecord team = TeamCodec.teamFromMap(row.key(), entry);
                if (team == null) {
                    messages.warning(LogTag.PERSISTENCE, "console.record_isolated", Map.of("record", row.key()));
                    continue;
                }
                knownTeamVersions.put(team.id(), team.version());
                registry.register(team);
            } else {
                TeamInvite invite = TeamCodec.inviteFromMap(row.key(), entry);
                if (invite == null) {
                    messages.warning(LogTag.PERSISTENCE, "console.record_isolated", Map.of("record", row.key()));
                    continue;
                }
                knownInvites.add(invite.id());
                if (invite.isExpired(now)) {
                    continue;
                }
                registry.addInvite(invite);
            }
        }
    }

    @Override
    public boolean saveAll(TeamRegistry registry) {
        String failureText = "";
        for (TeamRecord team : registry.teams()) {
            Long known = knownTeamVersions.get(team.id());
            if (known != null && known == team.version()) {
                continue;
            }
            Throwable failure = failureOf(shared.put(TEAM_NAMESPACE, String.valueOf(team.id()),
                    YamlFiles.dump(TeamCodec.teamToMap(team))));
            if (failure != null) {
                if (failureText.isEmpty()) {
                    failureText = String.valueOf(failure);
                }
            } else {
                knownTeamVersions.put(team.id(), team.version());
            }
        }
        for (UUID teamId : List.copyOf(knownTeamVersions.keySet())) {
            if (registry.team(teamId) != null) {
                continue;
            }
            Throwable failure = failureOf(shared.remove(TEAM_NAMESPACE, String.valueOf(teamId)));
            if (failure != null) {
                if (failureText.isEmpty()) {
                    failureText = String.valueOf(failure);
                }
            } else {
                knownTeamVersions.remove(teamId);
            }
        }
        for (TeamInvite invite : registry.invitesSnapshot()) {
            if (!knownInvites.add(invite.id())) {
                continue;
            }
            Throwable failure = failureOf(shared.put(INVITE_NAMESPACE, String.valueOf(invite.id()),
                    YamlFiles.dump(TeamCodec.inviteToMap(invite))));
            if (failure != null) {
                knownInvites.remove(invite.id());
                if (failureText.isEmpty()) {
                    failureText = String.valueOf(failure);
                }
            }
        }
        for (UUID inviteId : List.copyOf(knownInvites)) {
            if (registry.invite(inviteId) != null) {
                continue;
            }
            Throwable failure = failureOf(shared.remove(INVITE_NAMESPACE, String.valueOf(inviteId)));
            if (failure != null) {
                if (failureText.isEmpty()) {
                    failureText = String.valueOf(failure);
                }
            } else {
                knownInvites.remove(inviteId);
            }
        }
        if (!failureText.isEmpty()) {
            messages.warning(LogTag.PERSISTENCE, "console.save_failed",
                    Map.of("backend", backendId(), "error", failureText));
            return false;
        }
        return true;
    }

    public void refreshFromRemote(TeamRegistry registry) {
        CompletableFuture<List<SharedEntry>> rows = shared.list(TEAM_NAMESPACE);
        Throwable failure = failureOf(rows);
        if (failure != null) {
            messages.warning(LogTag.PERSISTENCE, "console.sync_refresh_error", Map.of("error", String.valueOf(failure)));
            return;
        }
        Set<UUID> seen = new HashSet<>();
        for (SharedEntry row : rows.getNow(List.of())) {
            YamlSection entry = YamlFiles.load(row.value());
            TeamRecord remote = entry == null || entry.isEmpty() ? null : TeamCodec.teamFromMap(row.key(), entry);
            if (remote == null) {
                continue;
            }
            seen.add(remote.id());
            knownTeamVersions.put(remote.id(), remote.version());
            TeamRecord local = registry.team(remote.id());
            if (local == null) {
                registry.register(remote);
            } else if (remote.version() > local.version()) {
                registry.refreshTeam(remote);
            }
        }
        for (TeamRecord local : List.copyOf(registry.teams())) {
            if (!seen.contains(local.id()) && knownTeamVersions.containsKey(local.id())) {
                registry.unregister(local.id());
                knownTeamVersions.remove(local.id());
            }
        }
    }

    private Throwable failureOf(CompletableFuture<?> future) {
        if (!AsyncWaits.awaitUntil(future, System.nanoTime() + TimeUnit.SECONDS.toNanos(5L))) {
            return new IllegalStateException("共享状态操作超时");
        }
        if (!future.isCompletedExceptionally()) {
            return null;
        }
        try {
            future.getNow(null);
            return null;
        } catch (CompletionException | CancellationException exception) {
            return exception.getCause() == null ? exception : exception.getCause();
        }
    }
}
