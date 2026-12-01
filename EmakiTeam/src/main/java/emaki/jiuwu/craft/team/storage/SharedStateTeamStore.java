package emaki.jiuwu.craft.team.storage;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;

import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.async.AsyncWaits;
import emaki.jiuwu.craft.corelib.api.data.SharedEntry;
import emaki.jiuwu.craft.corelib.api.data.SharedStateRepository;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.team.domain.TeamInvite;
import emaki.jiuwu.craft.team.domain.TeamRecord;
import emaki.jiuwu.craft.team.registry.TeamRegistry;

public final class SharedStateTeamStore implements TeamStore {

    private static final String TEAM_NAMESPACE = "emakiteam.team";
    private static final String INVITE_NAMESPACE = "emakiteam.invite";

    private final Plugin plugin;
    private final MessageService messages;
    private final SharedStateRepository shared;

    public SharedStateTeamStore(Plugin plugin, MessageService messages, SharedStateRepository shared) {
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
            messages.warning(null, "console.load_error",
                    Map.of("backend", backendId(), "error", String.valueOf(failure)));
            return;
        }
        long now = System.currentTimeMillis();
        for (SharedEntry row : rows.getNow(List.of())) {
            YamlSection entry = YamlFiles.load(row.value());
            if (entry == null || entry.isEmpty()) {
                messages.warning(null, "console.record_isolated", Map.of("record", row.key()));
                continue;
            }
            if (teams) {
                TeamRecord team = TeamCodec.teamFromMap(row.key(), entry);
                if (team == null) {
                    messages.warning(null, "console.record_isolated", Map.of("record", row.key()));
                    continue;
                }
                registry.register(team);
            } else {
                TeamInvite invite = TeamCodec.inviteFromMap(row.key(), entry);
                if (invite == null) {
                    messages.warning(null, "console.record_isolated", Map.of("record", row.key()));
                    continue;
                }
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
        failureText = writeNamespace(TEAM_NAMESPACE, teamRows(registry), failureText);
        failureText = writeNamespace(INVITE_NAMESPACE, inviteRows(registry), failureText);
        if (!failureText.isEmpty()) {
            messages.warning(null, "console.save_failed",
                    Map.of("backend", backendId(), "error", failureText));
            return false;
        }
        return true;
    }

    private Map<String, String> teamRows(TeamRegistry registry) {
        Map<String, String> rows = new LinkedHashMap<>();
        for (TeamRecord team : registry.teams()) {
            rows.put(String.valueOf(team.id()), YamlFiles.dump(TeamCodec.teamToMap(team)));
        }
        return rows;
    }

    private Map<String, String> inviteRows(TeamRegistry registry) {
        Map<String, String> rows = new LinkedHashMap<>();
        for (TeamInvite invite : registry.invitesSnapshot()) {
            rows.put(String.valueOf(invite.id()), YamlFiles.dump(TeamCodec.inviteToMap(invite)));
        }
        return rows;
    }

    private String writeNamespace(String namespace, Map<String, String> rows, String failureText) {
        String result = failureText;
        for (Map.Entry<String, String> row : rows.entrySet()) {
            Throwable failure = failureOf(shared.put(namespace, row.getKey(), row.getValue()));
            if (failure != null && result.isEmpty()) {
                result = String.valueOf(failure);
            }
        }
        CompletableFuture<List<SharedEntry>> existing = shared.list(namespace);
        if (failureOf(existing) == null) {
            for (SharedEntry row : existing.getNow(List.of())) {
                if (!rows.containsKey(row.key())) {
                    Throwable failure = failureOf(shared.remove(namespace, row.key()));
                    if (failure != null && result.isEmpty()) {
                        result = String.valueOf(failure);
                    }
                }
            }
        }
        return result;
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
