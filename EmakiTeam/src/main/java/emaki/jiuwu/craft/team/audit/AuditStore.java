package emaki.jiuwu.craft.team.audit;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import emaki.jiuwu.craft.corelib.api.async.AsyncWaits;
import emaki.jiuwu.craft.corelib.api.data.DomainSaveResult;
import emaki.jiuwu.craft.corelib.api.data.DomainSnapshot;
import emaki.jiuwu.craft.corelib.api.data.PlayerDomainRepository;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.team.log.TeamLogTag;

public final class AuditStore {

    private static final String DATA_VERSION = "1.0.0";
    private static final String DOMAIN = "emakiteam.audit";
    private static final int SCHEMA_VERSION = 1;

    private final MessageService messages;
    private final File file;
    private final PlayerDomainRepository repository;
    private final Map<UUID, Long> revisions = new ConcurrentHashMap<>();

    public AuditStore(MessageService messages, File dataFolder, PlayerDomainRepository repository) {
        this.messages = messages;
        this.file = new File(dataFolder, "audit.yml");
        this.repository = repository;
    }

    public Map<UUID, List<AuditRecord>> loadAll() {
        return repository == null ? loadFile() : loadDatabase();
    }

    public boolean saveAll(Map<UUID, List<AuditRecord>> all, Set<UUID> dirty) {
        return repository == null ? saveFile(all) : saveDatabase(all, dirty);
    }

    private Map<UUID, List<AuditRecord>> loadFile() {
        Map<UUID, List<AuditRecord>> result = new LinkedHashMap<>();
        if (!file.isFile()) {
            return result;
        }
        YamlSection root = YamlFiles.load(file);
        if (root == null || root.isEmpty()) {
            return result;
        }
        YamlSection teams = root.getSection("teams");
        if (teams == null) {
            return result;
        }
        for (String key : teams.getKeys(false)) {
            YamlSection entry = teams.getSection(key);
            if (entry == null) {
                continue;
            }
            try {
                UUID teamId = UUID.fromString(key);
                result.put(teamId, parseRows(teamId, entry.getStringList("records")));
            } catch (RuntimeException ignored) {
            }
        }
        return result;
    }

    private boolean saveFile(Map<UUID, List<AuditRecord>> all) {
        Map<String, Object> teams = new LinkedHashMap<>();
        for (Map.Entry<UUID, List<AuditRecord>> entry : all.entrySet()) {
            Map<String, Object> section = new LinkedHashMap<>();
            section.put("records", rowsOf(entry.getValue()));
            teams.put(String.valueOf(entry.getKey()), section);
        }
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("version", DATA_VERSION);
        values.put("teams", teams);
        try {
            YamlFiles.save(file, values);
            return true;
        } catch (IOException exception) {
            messages.warning(TeamLogTag.AUDIT, "console.audit_save_failed",
                    Map.of("team", "*", "error", String.valueOf(exception.getMessage())));
            return false;
        }
    }

    private Map<UUID, List<AuditRecord>> loadDatabase() {
        Map<UUID, List<AuditRecord>> result = new LinkedHashMap<>();
        CompletableFuture<List<UUID>> owners = repository.listPlayers(DOMAIN);
        Throwable failure = failureOf(owners);
        if (failure != null) {
            messages.warning(TeamLogTag.AUDIT, "console.audit_load_error", Map.of("error", String.valueOf(failure)));
            return result;
        }
        for (UUID teamId : owners.getNow(List.of())) {
            CompletableFuture<DomainSnapshot> load = repository.load(teamId, DOMAIN);
            failure = failureOf(load);
            if (failure != null) {
                messages.warning(TeamLogTag.AUDIT, "console.audit_load_error", Map.of("error", String.valueOf(failure)));
                continue;
            }
            DomainSnapshot snapshot = load.getNow(null);
            if (snapshot == null || snapshot.payload().length == 0) {
                continue;
            }
            revisions.put(teamId, snapshot.revision());
            YamlSection root = YamlFiles.load(new String(snapshot.payload(), StandardCharsets.UTF_8));
            if (root == null) {
                continue;
            }
            result.put(teamId, parseRows(teamId, root.getStringList("records")));
        }
        return result;
    }

    private boolean saveDatabase(Map<UUID, List<AuditRecord>> all, Set<UUID> dirty) {
        boolean saved = true;
        for (UUID teamId : dirty) {
            List<AuditRecord> records = all.get(teamId);
            if (records == null) {
                continue;
            }
            if (!saveRow(teamId, records)) {
                saved = false;
            }
        }
        return saved;
    }

    private boolean saveRow(UUID teamId, List<AuditRecord> records) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("records", rowsOf(records));
        byte[] payload = YamlFiles.dump(values).getBytes(StandardCharsets.UTF_8);
        long expected = revisions.getOrDefault(teamId, 0L);
        DomainSaveResult result = commit(teamId, payload, expected);
        if (result != null && result.outcome() == DomainSaveResult.Outcome.STALE) {
            refreshRevision(teamId);
            result = commit(teamId, payload, revisions.getOrDefault(teamId, 0L));
        }
        if (result != null && result.outcome() == DomainSaveResult.Outcome.COMMITTED) {
            revisions.put(teamId, result.revision());
            return true;
        }
        messages.warning(TeamLogTag.AUDIT, "console.audit_save_failed",
                Map.of("team", String.valueOf(teamId), "error", result == null ? "unknown" : String.valueOf(result.outcome())));
        return false;
    }

    private DomainSaveResult commit(UUID teamId, byte[] payload, long expectedRevision) {
        CompletableFuture<DomainSaveResult> save = repository.save(teamId, DOMAIN, null, payload,
                SCHEMA_VERSION, expectedRevision);
        if (failureOf(save) != null) {
            return null;
        }
        return save.getNow(null);
    }

    private void refreshRevision(UUID teamId) {
        CompletableFuture<DomainSnapshot> load = repository.load(teamId, DOMAIN);
        if (failureOf(load) != null) {
            return;
        }
        DomainSnapshot snapshot = load.getNow(null);
        if (snapshot != null) {
            revisions.put(teamId, snapshot.revision());
        }
    }

    private List<String> rowsOf(List<AuditRecord> records) {
        List<String> rows = new ArrayList<>(records.size());
        for (AuditRecord record : records) {
            rows.add(record.id() + "|" + record.time() + "|" + (record.operator() == null ? "" : record.operator())
                    + "|" + sanitize(record.operatorName()) + "|" + sanitize(record.action())
                    + "|" + sanitize(record.target()) + "|" + sanitize(record.detail()) + "|" + sanitize(record.result()));
        }
        return rows;
    }

    private List<AuditRecord> parseRows(UUID teamId, List<String> rows) {
        List<AuditRecord> result = new ArrayList<>(rows.size());
        for (String row : rows) {
            String[] parts = row.split("\\|", -1);
            if (parts.length != 8) {
                continue;
            }
            try {
                result.add(new AuditRecord(parts[0], teamId,
                        parts[2].isEmpty() ? null : UUID.fromString(parts[2]),
                        parts[3], parts[4], parts[5], parts[6],
                        Long.parseLong(parts[1]), parts[7]));
            } catch (RuntimeException ignored) {
            }
        }
        return result;
    }

    private static String sanitize(String raw) {
        return raw == null ? "" : raw.replace('|', '/');
    }

    private Throwable failureOf(CompletableFuture<?> future) {
        if (!AsyncWaits.awaitUntil(future, System.nanoTime() + TimeUnit.SECONDS.toNanos(5L))) {
            return new IllegalStateException("审计存储操作超时");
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
