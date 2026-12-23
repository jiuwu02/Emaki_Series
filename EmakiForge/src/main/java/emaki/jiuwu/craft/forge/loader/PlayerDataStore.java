package emaki.jiuwu.craft.forge.loader;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.function.Consumer;
import java.util.logging.Level;

import emaki.jiuwu.craft.corelib.api.async.AsyncFailures;
import emaki.jiuwu.craft.corelib.api.data.DomainSaveResult;
import emaki.jiuwu.craft.corelib.api.data.DomainSnapshot;
import emaki.jiuwu.craft.corelib.api.data.PlayerDataLease;
import emaki.jiuwu.craft.corelib.api.data.PlayerDomainRepository;
import emaki.jiuwu.craft.corelib.api.async.AsyncFileAccess.DrainResult;
import emaki.jiuwu.craft.corelib.api.config.ConfigNodes;
import emaki.jiuwu.craft.corelib.api.math.Numbers;
import emaki.jiuwu.craft.corelib.api.yaml.AsyncYamlAccess;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.forge.EmakiForgePlugin;
import emaki.jiuwu.craft.forge.model.PlayerData;
import emaki.jiuwu.craft.corelib.api.debug.FailureRecorder;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.log.LogTag;

public final class PlayerDataStore {

    private static final String META_KEY = "_meta";
    private static final String DATABASE_DOMAIN = "forge";
    private static final int DATABASE_SCHEMA_VERSION = 1;

    private record PersistentVersion(long epoch, long revision, boolean tombstone) {

        private boolean isNewerThan(PersistentVersion other) {
            if (other == null) {
                return true;
            }
            return epoch > other.epoch || epoch == other.epoch && revision > other.revision;
        }
    }

    private record LoadedPlayerData(PlayerData data, PersistentVersion version) {
    }

    public record FlushResult(int savedEntries,
            int failedEntries,
            int remainingDirtyEntries,
            DrainResult drainResult) {

        public boolean clean() {
            return failedEntries == 0
                    && remainingDirtyEntries == 0
                    && drainResult != null
                    && drainResult.drained()
                    && drainResult.failures().isEmpty();
        }
    }

    public enum GuaranteeCounterUpdate {
        NONE,
        INCREMENT,
        RESET
    }

    private final EmakiForgePlugin plugin;
    private final Supplier<AsyncYamlAccess> asyncYamlFilesSupplier;
    private final PlayerDataCache cache = new PlayerDataCache();
    private final Map<String, PersistentVersion> persistentVersions = new ConcurrentHashMap<>();
    private final Map<String, Long> databaseRevisions = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> sessionEpochs = new ConcurrentHashMap<>();
    private final Map<String, CompletableFuture<Boolean>> closingSessions = new ConcurrentHashMap<>();
    private final Map<String, CompletableFuture<Void>> persistenceTails = new HashMap<>();
    private final Object persistenceLock = new Object();
    private volatile PlayerDomainRepository databaseRepository;
    private volatile PlayerDataLease databaseLease;
    private CompletableFuture<FlushResult> flushFuture;

    public PlayerDataStore(EmakiForgePlugin plugin, Supplier<AsyncYamlAccess> asyncYamlFilesSupplier) {
        this.plugin = plugin;
        this.asyncYamlFilesSupplier = asyncYamlFilesSupplier;
    }

    public void attachDatabase(PlayerDomainRepository databaseRepository, PlayerDataLease databaseLease) {
        this.databaseRepository = databaseRepository;
        this.databaseLease = databaseLease;
    }

    public void load() {
        if (databaseRepository != null) {
            return;
        }
        File directory = plugin.dataPath("data").toFile();
        try {
            YamlFiles.ensureDirectory(directory.toPath());
        } catch (IOException exception) {
            plugin.messageService().warning(LogTag.PERSISTENCE, "console.player_data_directory_create_failed", Map.of(
                    "path", directory.getPath()
            ));
            return;
        }
        recoverPersistentVersions(directory);
    }

    public CompletableFuture<PlayerData> beginSession(UUID uuid) {
        if (uuid == null) {
            return CompletableFuture.completedFuture(null);
        }
        String key = uuid.toString();
        CompletableFuture<Boolean> closing = closingSessions.get(key);
        if (closing == null) {
            return beginSessionNow(key);
        }
        return closing.handle((saved, throwable) -> throwable == null && Boolean.TRUE.equals(saved))
                .thenCompose(closed -> closed
                        ? beginSessionNow(key)
                        : CompletableFuture.completedFuture(currentSnapshot(key)));
    }

    private CompletableFuture<PlayerData> beginSessionNow(String key) {
        PlayerDomainRepository repository = databaseRepository;
        File file = playerFile(key);
        boolean existingFile = repository != null || file.exists();
        PlayerDataCache.LoadTicket ticket = cache.beginSession(key, existingFile);
        if (ticket == null) {
            return CompletableFuture.completedFuture(null);
        }
        if (repository != null) {
            return beginDatabaseSession(key, ticket, repository);
        }
        if (!existingFile) {
            PlayerData created = new PlayerData(key);
            PersistentVersion recovered = persistentVersions.get(key);
            long epoch = reserveEpoch(key, recovered);
            cache.installLoaded(ticket, created, epoch, 0L);
            return CompletableFuture.completedFuture(created.copy());
        }

        AsyncYamlAccess asyncYamlFiles = asyncYamlFiles();
        if (asyncYamlFiles == null) {
            return CompletableFuture.completedFuture(loadSynchronously(ticket, file));
        }
        return asyncYamlFiles.load(file)
                .thenApply(section -> {
                    LoadedPlayerData recovered = decodePlayerData(key, section);
                    persistentVersions.merge(key, recovered.version(), this::newerVersion);
                    return cache.installLoaded(
                            ticket,
                            recovered.data(),
                            reserveEpoch(key, recovered.version()),
                            0L
                    ) == PlayerDataCache.CommitResult.COMMITTED
                            ? recovered.data().copy()
                            : null;
                })
                .exceptionally(throwable -> {
                    logLoadFailure(key, AsyncFailures.unwrapOnce(throwable));
                    PlayerData fallback = new PlayerData(key);
                    return cache.installLoadFailure(ticket, fallback) == PlayerDataCache.CommitResult.COMMITTED
                            ? fallback.copy()
                            : null;
                });
    }

    private CompletableFuture<PlayerData> beginDatabaseSession(String key,
            PlayerDataCache.LoadTicket ticket,
            PlayerDomainRepository repository) {
        return acquireDatabaseLease(key)
                .thenCompose(ignored -> repository.load(UUID.fromString(key), DATABASE_DOMAIN))
                .thenApply(snapshot -> {
                    if (snapshot != null) {
                        databaseRevisions.put(key, snapshot.revision());
                    }
                    PlayerData loaded = decodeDatabasePlayerData(key, snapshot);
                    return cache.installLoaded(ticket, loaded, reserveEpoch(key, null), 0L)
                            == PlayerDataCache.CommitResult.COMMITTED
                                    ? loaded.copy()
                                    : null;
                })
                .exceptionally(throwable -> {
                    logLoadFailure(key, AsyncFailures.unwrapOnce(throwable));
                    PlayerData fallback = new PlayerData(key);
                    return cache.installLoadFailure(ticket, fallback) == PlayerDataCache.CommitResult.COMMITTED
                            ? fallback.copy()
                            : null;
                });
    }

    private PlayerData decodeDatabasePlayerData(String key, DomainSnapshot snapshot) {
        if (snapshot == null || snapshot.payload().length == 0) {
            return new PlayerData(key);
        }
        return PlayerData.fromConfig(key,
                YamlFiles.load(new String(snapshot.payload(), StandardCharsets.UTF_8)));
    }

    public long currentGeneration(UUID uuid) {
        return uuid == null ? 0L : cache.generation(uuid.toString());
    }

    public long ensureCurrentGeneration(UUID uuid) {
        Objects.requireNonNull(uuid, "uuid");
        requestSessionLoad(uuid);
        return cache.generation(uuid.toString());
    }

    public boolean isCurrentGeneration(UUID uuid, long generation) {
        return uuid != null && cache.isCurrentGeneration(uuid.toString(), generation);
    }

    public boolean isSessionWritable(UUID uuid) {
        return uuid != null && cache.isWritable(uuid.toString());
    }

    public PlayerData get(UUID uuid) {
        if (uuid == null) {
            return null;
        }
        requestSessionLoad(uuid);
        return currentSnapshot(uuid.toString());
    }

    public PlayerData getLoaded(UUID uuid) {
        return uuid == null ? null : currentSnapshot(uuid.toString());
    }

    public CompletableFuture<Boolean> saveAsync(UUID uuid) {
        if (uuid == null || cache.isSealed()) {
            return CompletableFuture.completedFuture(false);
        }
        PlayerDataCache.SaveTicket ticket = cache.snapshotForSave(uuid.toString(), false);
        return saveTicket(ticket);
    }

    public CompletableFuture<Boolean> saveAndClearAsync(UUID uuid) {
        return saveAndClearAsync(uuid, 0L);
    }

    public CompletableFuture<Boolean> saveAndClearAsync(UUID uuid, long expectedGeneration) {
        if (uuid == null || cache.isSealed()) {
            return CompletableFuture.completedFuture(false);
        }
        String key = uuid.toString();
        PlayerDataCache.SaveTicket ticket = cache.snapshotForSave(key, expectedGeneration, true);
        CompletableFuture<Boolean> closing;
        if (ticket == null) {
            closing = CompletableFuture.completedFuture(false);
        } else {
            closing = saveTicket(ticket);
            closingSessions.put(key, closing);
            closing.whenComplete((ignored, throwable) -> closingSessions.remove(key, closing));
        }
        PlayerDataLease lease = databaseLease;
        if (lease == null) {
            return closing;
        }
        return closing.whenComplete((ignored, throwable) -> lease.release(uuid));
    }

    public CompletableFuture<Integer> saveAllAsync() {
        if (cache.isSealed()) {
            return CompletableFuture.completedFuture(0);
        }
        List<PlayerDataCache.SaveTicket> tickets = cache.snapshotDirtyEntries();
        if (tickets.isEmpty()) {
            return CompletableFuture.completedFuture(0);
        }
        List<CompletableFuture<Boolean>> futures = new ArrayList<>(tickets.size());
        for (PlayerDataCache.SaveTicket ticket : tickets) {
            futures.add(saveTicket(ticket));
        }
        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                .thenApply(ignored -> {
                    int saved = 0;
                    for (CompletableFuture<Boolean> future : futures) {
                        if (Boolean.TRUE.equals(future.getNow(false))) {
                            saved++;
                        }
                    }
                    return saved;
                });
    }

    public CompletableFuture<Void> waitForPendingSaves() {
        CompletableFuture<Void> logicalIdle = cache.waitForIdle();
        CompletableFuture<Void> persistentIdle = persistenceIdle();
        return CompletableFuture.allOf(logicalIdle, persistentIdle).thenCompose(ignored -> {
            AsyncYamlAccess asyncYamlFiles = asyncYamlFiles();
            return asyncYamlFiles == null
                    ? CompletableFuture.completedFuture(null)
                    : asyncYamlFiles.waitForIdle();
        });
    }

    public synchronized CompletableFuture<FlushResult> flushAndSealAsync(long timeout, TimeUnit unit) {
        if (flushFuture != null) {
            return flushFuture;
        }
        Objects.requireNonNull(unit, "unit");
        cache.seal();

        List<PlayerDataCache.SaveTicket> tickets = cache.snapshotDirtyEntries();
        List<CompletableFuture<Boolean>> saveFutures = new ArrayList<>(tickets.size());
        for (PlayerDataCache.SaveTicket ticket : tickets) {
            saveFutures.add(saveTicket(ticket));
        }
        CompletableFuture<Void> savesComplete = saveFutures.isEmpty()
                ? CompletableFuture.completedFuture(null)
                : CompletableFuture.allOf(saveFutures.toArray(CompletableFuture[]::new));
        AsyncYamlAccess asyncYamlFiles = asyncYamlFiles();
        CompletableFuture<Void> pending = CompletableFuture.allOf(savesComplete, persistenceIdle())
                .handle((ignored, throwable) -> null)
                .thenCompose(ignored -> asyncYamlFiles == null
                        ? CompletableFuture.completedFuture(null)
                        : asyncYamlFiles.waitForIdle());
        if (timeout >= 0L) {
            pending = pending.orTimeout(Math.max(0L, timeout), unit);
        }
        flushFuture = pending.handle((ignored, throwable) -> {
            int savedEntries = 0;
            for (CompletableFuture<Boolean> saveFuture : saveFutures) {
                if (saveFuture.isDone() && !saveFuture.isCompletedExceptionally()
                        && Boolean.TRUE.equals(saveFuture.getNow(false))) {
                    savedEntries++;
                }
            }
            int failedEntries = tickets.size() - savedEntries;
            int pendingOperations = asyncYamlFiles == null
                    ? (int) saveFutures.stream().filter(future -> !future.isDone()).count()
                    : asyncYamlFiles.pendingOperationCount();
            List<Throwable> failures = throwable == null
                    ? List.of()
                    : List.of(AsyncFailures.unwrapOnce(throwable));
            DrainResult drainResult = DrainResult.of(
                    throwable == null && pendingOperations == 0,
                    pendingOperations,
                    failures
            );
            return new FlushResult(savedEntries, failedEntries, cache.dirtyCount(), drainResult);
        });
        return flushFuture;
    }

    public void clear(UUID uuid) {
        if (uuid != null) {
            cache.removeCurrent(uuid.toString());
        }
    }

    public CompletableFuture<Boolean> deleteAsync(UUID uuid) {
        if (uuid == null || cache.isSealed()) {
            return CompletableFuture.completedFuture(false);
        }
        String key = uuid.toString();
        cache.removeCurrent(key);
        PlayerDomainRepository repository = databaseRepository;
        if (repository != null) {
            return enqueuePersistence(key,
                    () -> persistDatabaseSnapshot(key, true, Map.of("uuid", key), repository));
        }
        return enqueuePersistence(key, () -> loadPersistentVersion(key).thenCompose(current -> {
            PersistentVersion tombstone = new PersistentVersion(reserveEpoch(key, current), 0L, true);
            return persistSnapshot(key, tombstone, Map.of("uuid", key));
        }));
    }

    public void recordCraft(UUID uuid, String recipeId) {
        mutate(uuid, 0L, data -> data.recordCraft(recipeId, Instant.now().toString()));
    }

    public boolean recordCraftIfCurrent(UUID uuid, long generation, String recipeId) {
        return mutate(uuid, generation, data -> data.recordCraft(recipeId, Instant.now().toString()));
    }

    public boolean recordSuccessfulForgeIfCurrent(UUID uuid,
            long generation,
            String recipeId,
            GuaranteeCounterUpdate guaranteeUpdate) {
        String timestamp = Instant.now().toString();
        GuaranteeCounterUpdate update = guaranteeUpdate == null ? GuaranteeCounterUpdate.NONE : guaranteeUpdate;
        return mutate(uuid, generation, data -> {
            if (update == GuaranteeCounterUpdate.INCREMENT) {
                data.incrementGuaranteeCounter(recipeId);
            } else if (update == GuaranteeCounterUpdate.RESET) {
                data.resetGuaranteeCounter(recipeId);
            }
            data.recordCraft(recipeId, timestamp);
        });
    }

    public boolean hasCrafted(UUID uuid, String recipeId) {
        if (uuid == null) {
            return false;
        }
        requestSessionLoad(uuid);
        Boolean crafted = cache.read(uuid.toString(), data -> data.hasCrafted(recipeId));
        return Boolean.TRUE.equals(crafted);
    }

    public int craftCount(UUID uuid, String recipeId) {
        if (uuid == null) {
            return 0;
        }
        requestSessionLoad(uuid);
        Integer count = cache.read(uuid.toString(), data -> data.craftCount(recipeId));
        return count == null ? 0 : count;
    }

    public int guaranteeCounter(UUID uuid, String key) {
        if (uuid == null) {
            return 0;
        }
        requestSessionLoad(uuid);
        Integer counter = cache.read(uuid.toString(), data -> data.guaranteeCounter(key));
        return counter == null ? 0 : counter;
    }

    public int guaranteeCounterIfCurrent(UUID uuid, long generation, String key) {
        if (!isCurrentGeneration(uuid, generation)) {
            return 0;
        }
        Integer counter = cache.read(uuid.toString(), data -> data.guaranteeCounter(key));
        return counter == null ? 0 : counter;
    }

    public void incrementGuaranteeCounter(UUID uuid, String key) {
        mutate(uuid, 0L, data -> data.incrementGuaranteeCounter(key));
    }

    public boolean incrementGuaranteeCounterIfCurrent(UUID uuid, long generation, String key) {
        return mutate(uuid, generation, data -> data.incrementGuaranteeCounter(key));
    }

    public void resetGuaranteeCounter(UUID uuid, String key) {
        mutate(uuid, 0L, data -> data.resetGuaranteeCounter(key));
    }

    public boolean resetGuaranteeCounterIfCurrent(UUID uuid, long generation, String key) {
        return mutate(uuid, generation, data -> data.resetGuaranteeCounter(key));
    }

    private boolean mutate(UUID uuid, long expectedGeneration, Consumer<PlayerData> mutation) {
        if (uuid == null) {
            return false;
        }
        if (expectedGeneration <= 0L) {
            requestSessionLoad(uuid);
        }
        return cache.update(uuid.toString(), expectedGeneration, mutation);
    }

    private CompletableFuture<Boolean> saveTicket(PlayerDataCache.SaveTicket ticket) {
        if (ticket == null) {
            return CompletableFuture.completedFuture(false);
        }
        return cache.enqueueSave(ticket, this::writeSnapshot);
    }

    private CompletableFuture<Boolean> writeSnapshot(PlayerDataCache.SaveTicket ticket) {
        PlayerDomainRepository repository = databaseRepository;
        if (repository != null) {
            Map<String, Object> snapshot = ticket.tombstone()
                    ? Map.of("uuid", ticket.uuid())
                    : ticket.snapshot().toMap();
            return enqueuePersistence(ticket.uuid(),
                    () -> persistDatabaseSnapshot(ticket.uuid(), ticket.tombstone(), snapshot, repository));
        }
        PersistentVersion incoming = new PersistentVersion(
                ticket.epoch(),
                ticket.persistentRevision(),
                ticket.tombstone()
        );
        Map<String, Object> snapshot = ticket.tombstone()
                ? Map.of("uuid", ticket.uuid())
                : ticket.snapshot().toMap();
        return enqueuePersistence(ticket.uuid(), () -> loadPersistentVersion(ticket.uuid()).thenCompose(current -> {
            if (!incoming.isNewerThan(current)) {
                return CompletableFuture.completedFuture(incoming.equals(current));
            }
            return persistSnapshot(ticket.uuid(), incoming, snapshot);
        }));
    }

    private CompletableFuture<Void> persistenceIdle() {
        synchronized (persistenceLock) {
            return persistenceTails.isEmpty()
                    ? CompletableFuture.completedFuture(null)
                    : CompletableFuture.allOf(persistenceTails.values().toArray(CompletableFuture[]::new));
        }
    }

    private CompletableFuture<Boolean> enqueuePersistence(String uuid,
            Supplier<CompletableFuture<Boolean>> operation) {
        CompletableFuture<Boolean> result;
        CompletableFuture<Void> tail;
        synchronized (persistenceLock) {
            CompletableFuture<Void> previous = persistenceTails.getOrDefault(
                    uuid,
                    CompletableFuture.completedFuture(null)
            );
            result = previous.handle((ignored, throwable) -> null).thenCompose(ignored -> {
                try {
                    CompletableFuture<Boolean> submitted = operation.get();
                    return submitted == null ? CompletableFuture.completedFuture(false) : submitted;
                } catch (RuntimeException exception) {
                    return CompletableFuture.failedFuture(exception);
                }
            });
            tail = result.handle((ignored, throwable) -> null);
            persistenceTails.put(uuid, tail);
        }
        CompletableFuture<Void> completedTail = tail;
        tail.whenComplete((ignored, throwable) -> {
            synchronized (persistenceLock) {
                persistenceTails.remove(uuid, completedTail);
            }
        });
        return result;
    }

    private CompletableFuture<PersistentVersion> loadPersistentVersion(String uuid) {
        File file = playerFile(uuid);
        PersistentVersion recovered = persistentVersions.get(uuid);
        if (!file.exists()) {
            return CompletableFuture.completedFuture(recovered == null
                    ? new PersistentVersion(0L, 0L, false)
                    : recovered);
        }
        AsyncYamlAccess asyncYamlFiles = asyncYamlFiles();
        if (asyncYamlFiles == null) {
            try {
                PersistentVersion current = persistentVersion(YamlFiles.load(file));
                return CompletableFuture.completedFuture(newerVersion(recovered, current));
            } catch (RuntimeException exception) {
                logSaveFailure(uuid, exception);
                return CompletableFuture.failedFuture(exception);
            }
        }
        return asyncYamlFiles.load(file).handle((section, throwable) -> {
            if (throwable != null) {
                Throwable cause = AsyncFailures.unwrapOnce(throwable);
                logSaveFailure(uuid, cause);
                throw new CompletionException(cause);
            }
            return newerVersion(recovered, persistentVersion(section));
        });
    }

    private CompletableFuture<Boolean> persistSnapshot(String uuid,
            PersistentVersion version,
            Map<String, Object> dataSnapshot) {
        Map<String, Object> serialized = new LinkedHashMap<>();
        if (dataSnapshot != null) {
            serialized.putAll(dataSnapshot);
        }
        serialized.put(META_KEY, Map.of(
                "epoch", version.epoch(),
                "revision", version.revision(),
                "tombstone", version.tombstone()
        ));
        File file = playerFile(uuid);
        AsyncYamlAccess asyncYamlFiles = asyncYamlFiles();
        if (asyncYamlFiles == null) {
            try {
                YamlFiles.save(file, serialized);
                persistentVersions.merge(uuid, version, this::newerVersion);
                return CompletableFuture.completedFuture(true);
            } catch (IOException exception) {
                logSaveFailure(uuid, exception);
                return CompletableFuture.completedFuture(false);
            }
        }
        return asyncYamlFiles.save(file, serialized)
                .thenApply(ignored -> {
                    persistentVersions.merge(uuid, version, this::newerVersion);
                    return true;
                })
                .exceptionally(throwable -> {
                    logSaveFailure(uuid, AsyncFailures.unwrapOnce(throwable));
                    return false;
                });
    }

    private CompletableFuture<Boolean> persistDatabaseSnapshot(String uuid,
            boolean tombstone,
            Map<String, Object> dataSnapshot,
            PlayerDomainRepository repository) {
        byte[] payload = tombstone
                ? new byte[0]
                : YamlFiles.dump(dataSnapshot).getBytes(StandardCharsets.UTF_8);
        long expectedRevision = databaseRevisions.getOrDefault(uuid, 0L);
        return repository
                .save(UUID.fromString(uuid), DATABASE_DOMAIN, null, payload, DATABASE_SCHEMA_VERSION,
                        expectedRevision)
                .handle((result, throwable) -> {
                    if (throwable == null && result != null
                            && result.outcome() == DomainSaveResult.Outcome.COMMITTED) {
                        databaseRevisions.put(uuid, result.revision());
                        return true;
                    }
                    Throwable failure = throwable == null
                            ? new IllegalStateException("数据库保存未提交: "
                                    + (result == null ? "unknown" : result.outcome()))
                            : AsyncFailures.unwrapOnce(throwable);
                    logSaveFailure(uuid, failure);
                    return false;
                });
    }

    private CompletableFuture<Void> acquireDatabaseLease(String uuid) {
        PlayerDataLease lease = databaseLease;
        if (lease == null) {
            return CompletableFuture.completedFuture(null);
        }
        return attemptLease(lease, uuid, 5);
    }

    private CompletableFuture<Void> attemptLease(PlayerDataLease lease, String uuid, int attemptsLeft) {
        return lease.acquire(UUID.fromString(uuid)).thenCompose(acquired -> {
            if (Boolean.TRUE.equals(acquired)) {
                return CompletableFuture.completedFuture(null);
            }
            if (attemptsLeft <= 1) {
                return CompletableFuture.failedFuture(new IllegalStateException("数据租约获取失败: " + uuid));
            }
            return CompletableFuture.runAsync(() -> { },
                            CompletableFuture.delayedExecutor(2L, TimeUnit.SECONDS))
                    .thenCompose(ignored -> attemptLease(lease, uuid, attemptsLeft - 1));
        });
    }

    private LoadedPlayerData decodePlayerData(String uuid, YamlSection section) {
        PersistentVersion version = persistentVersion(section);
        PlayerData data = version.tombstone()
                ? new PlayerData(uuid)
                : PlayerData.fromConfig(uuid, section);
        return new LoadedPlayerData(data, version);
    }

    private PersistentVersion persistentVersion(YamlSection section) {
        Object metadata = section == null ? null : section.get(META_KEY);
        long epoch = Math.max(0L, Numbers.tryParseLong(ConfigNodes.get(metadata, "epoch"), 0L));
        long revision = Math.max(0L, Numbers.tryParseLong(ConfigNodes.get(metadata, "revision"), 0L));
        boolean tombstone = ConfigNodes.bool(metadata, "tombstone", false);
        return new PersistentVersion(epoch, revision, tombstone);
    }

    private PersistentVersion newerVersion(PersistentVersion first, PersistentVersion second) {
        if (first == null) {
            return second == null ? new PersistentVersion(0L, 0L, false) : second;
        }
        if (second == null) {
            return first;
        }
        if (second.isNewerThan(first)) {
            return second;
        }
        if (first.isNewerThan(second)) {
            return first;
        }
        return first.tombstone() ? first : second;
    }

    private long reserveEpoch(String uuid, PersistentVersion version) {
        long observed = version == null ? 0L : Math.max(0L, version.epoch());
        AtomicLong counter = sessionEpochs.computeIfAbsent(uuid, ignored -> new AtomicLong(observed));
        while (true) {
            long current = counter.get();
            long base = Math.max(current, observed);
            long next = base == Long.MAX_VALUE ? Long.MAX_VALUE : base + 1L;
            if (counter.compareAndSet(current, next)) {
                return next;
            }
        }
    }

    private void recoverPersistentVersions(File directory) {
        File[] files = directory == null ? null : directory.listFiles(file -> file.isFile()
                && file.getName().endsWith(".yml"));
        if (files == null) {
            return;
        }
        for (File file : files) {
            String name = file.getName();
            String uuid = name.substring(0, name.length() - 4);
            try {
                UUID.fromString(uuid);
                PersistentVersion recovered = persistentVersion(YamlFiles.load(file));
                persistentVersions.put(uuid, recovered);
                sessionEpochs.computeIfAbsent(uuid, ignored -> new AtomicLong())
                        .accumulateAndGet(recovered.epoch(), Math::max);
            } catch (IllegalArgumentException ignored) {
                FailureRecorder.recordIgnoredFailure("EmakiForge", "PlayerDataStore.java#1", ignored);
            } catch (RuntimeException exception) {
                logLoadFailure(uuid, exception);
            }
        }
    }

    private void requestSessionLoad(UUID uuid) {
        String key = uuid.toString();
        if (cache.contains(key) || cache.isSealed()) {
            return;
        }
        beginSession(uuid);
    }

    private PlayerData loadSynchronously(PlayerDataCache.LoadTicket ticket, File file) {
        try {
            LoadedPlayerData recovered = decodePlayerData(ticket.uuid(), YamlFiles.load(file));
            persistentVersions.merge(ticket.uuid(), recovered.version(), this::newerVersion);
            if (cache.installLoaded(
                    ticket,
                    recovered.data(),
                    reserveEpoch(ticket.uuid(), recovered.version()),
                    0L
            ) == PlayerDataCache.CommitResult.COMMITTED) {
                return recovered.data().copy();
            }
            return currentSnapshot(ticket.uuid());
        } catch (RuntimeException exception) {
            logLoadFailure(ticket.uuid(), exception);
            PlayerData fallback = new PlayerData(ticket.uuid());
            cache.installLoadFailure(ticket, fallback);
            return fallback.copy();
        }
    }

    private PlayerData currentSnapshot(String uuid) {
        PlayerDataCache.VersionedSnapshot snapshot = cache.snapshot(uuid);
        return snapshot == null ? null : snapshot.snapshot();
    }

    private File playerFile(String uuid) {
        return plugin.dataPath("data", uuid + ".yml").toFile();
    }

    private AsyncYamlAccess asyncYamlFiles() {
        return asyncYamlFilesSupplier == null ? null : asyncYamlFilesSupplier.get();
    }

    private void logLoadFailure(String uuid, Throwable throwable) {
        LogTags.send(plugin, LogTag.PERSISTENCE, Level.WARNING, "persistence.load_player_data_failed", Map.of("player", uuid), throwable);
    }

    private void logSaveFailure(String uuid, Throwable throwable) {
        plugin.messageService().warning(LogTag.PERSISTENCE, "console.player_data_save_failed", Map.of(
                "uuid", uuid,
                "error", String.valueOf(throwable == null ? "unknown" : throwable.getMessage())
        ));
    }
}
