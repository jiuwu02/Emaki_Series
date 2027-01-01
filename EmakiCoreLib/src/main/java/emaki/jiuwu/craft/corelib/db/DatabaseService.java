package emaki.jiuwu.craft.corelib.db;
import emaki.jiuwu.craft.corelib.api.db.DatabaseMaintenance;
import emaki.jiuwu.craft.corelib.api.db.JdbcPlayerDataLease;
import emaki.jiuwu.craft.corelib.api.db.JdbcPlayerDomainRepository;
import emaki.jiuwu.craft.corelib.api.db.JdbcSharedStateRepository;
import emaki.jiuwu.craft.corelib.api.db.JdbcTableWriter;
import emaki.jiuwu.craft.corelib.api.db.ModuleSchemaMigrator;
import emaki.jiuwu.craft.corelib.api.db.SchemaDialectBridge;
import emaki.jiuwu.craft.corelib.api.db.SchemaMigrator;
import emaki.jiuwu.craft.corelib.api.db.DatabaseDialect;
import emaki.jiuwu.craft.corelib.api.db.JdbcDrivers;
import emaki.jiuwu.craft.corelib.api.db.SingleWriterGate;

import emaki.jiuwu.craft.corelib.api.db.UuidBytes;
import emaki.jiuwu.craft.corelib.api.db.DatabaseConfig;
import emaki.jiuwu.craft.corelib.api.db.DbEngine;
import emaki.jiuwu.craft.corelib.api.db.JdbcReadonlyQuery;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.bukkit.plugin.java.JavaPlugin;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import emaki.jiuwu.craft.corelib.api.data.PlayerDataLease;
import emaki.jiuwu.craft.corelib.api.data.PlayerDomainRepository;
import emaki.jiuwu.craft.corelib.api.data.ReadonlyQuery;
import emaki.jiuwu.craft.corelib.api.data.SchemaDialect;
import emaki.jiuwu.craft.corelib.api.data.SchemaMigrations;
import emaki.jiuwu.craft.corelib.api.data.SharedStateRepository;
import emaki.jiuwu.craft.corelib.api.data.TableWriter;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccessProvider;

public final class DatabaseService {

    private final DatabaseConfig config;
    private final HikariDataSource dataSource;
    private final ExecutorService executor;
    private final ScheduledExecutorService leaseScheduler;
    private final JdbcPlayerDomainRepository repository;
    private final JdbcPlayerDataLease lease;
    private final JdbcSharedStateRepository sharedState;
    private final DatabaseMaintenance maintenance;
    private final SingleWriterGate writeGate;
    private final Set<UUID> heldLeases;
    private final MessageAccessProvider messageProvider;
    private final SchemaDialect schemaDialect;
    private final ReadonlyQuery readonlyQuery;
    private final SchemaMigrations schemaMigrations;
    private final TableWriter tableWriter;

    private DatabaseService(DatabaseConfig config, HikariDataSource dataSource, ExecutorService executor,
            ScheduledExecutorService leaseScheduler, JdbcPlayerDomainRepository repository,
            JdbcPlayerDataLease lease, JdbcSharedStateRepository sharedState, DatabaseMaintenance maintenance,
            SingleWriterGate writeGate, Set<UUID> heldLeases, MessageAccessProvider messageProvider, DatabaseDialect dialect) {
        this.config = config;
        this.dataSource = dataSource;
        this.executor = executor;
        this.leaseScheduler = leaseScheduler;
        this.repository = repository;
        this.lease = lease;
        this.sharedState = sharedState;
        this.maintenance = maintenance;
        this.writeGate = writeGate;
        this.heldLeases = heldLeases;
        this.messageProvider = messageProvider;
        this.schemaDialect = new SchemaDialectBridge(dialect);
        this.readonlyQuery = new JdbcReadonlyQuery(() -> dataSource);
        this.schemaMigrations = new ModuleSchemaMigrator(() -> dataSource, this.schemaDialect, writeGate);
        this.tableWriter = new JdbcTableWriter(() -> dataSource, executor, writeGate);
    }

    public static DatabaseService start(JavaPlugin plugin, DatabaseConfig config) throws Exception {
        DbEngine engine = DbEngine.resolve(config.engine(), config.host());
        DatabaseDialect dialect = DatabaseDialect.forEngine(engine);
        SingleWriterGate writeGate = SingleWriterGate.forEngine(engine);
        JdbcDrivers.register(engine);
        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setPoolName("emaki-db");
        hikariConfig.setJdbcUrl(JdbcDrivers.jdbcUrl(engine, config, plugin.getDataFolder().toPath()));
        hikariConfig.setDriverClassName(JdbcDrivers.driverClassName(engine));
        hikariConfig.setUsername(config.username());
        hikariConfig.setPassword(config.password());
        hikariConfig.setMaximumPoolSize(Math.max(1, config.poolSize()));
        hikariConfig.setInitializationFailTimeout(5000L);
        HikariDataSource dataSource = new HikariDataSource(hikariConfig);
        try (Connection connection = dataSource.getConnection()) {
            SchemaMigrator.run(connection, dialect, writeGate);
        } catch (Exception exception) {
            dataSource.close();
            throw exception;
        }
        MessageAccessProvider messageProvider = plugin instanceof MessageAccessProvider provider ? provider : null;
        MessageAccess messages = messageProvider == null ? null : messageProvider.messageService();
        AtomicInteger threadIndex = new AtomicInteger();
        ExecutorService executor = Executors.newFixedThreadPool(Math.max(2, config.poolSize() / 4), task -> {
            Thread thread = new Thread(task, "emaki-db-" + threadIndex.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
        JdbcPlayerDomainRepository repository = new JdbcPlayerDomainRepository(
                () -> dataSource, executor, config.serverId(), dialect, writeGate);
        Set<UUID> heldLeases = ConcurrentHashMap.newKeySet();
        JdbcPlayerDataLease lease = new JdbcPlayerDataLease(() -> dataSource, executor, config.serverId(),
                config.leaseTtlMillis(), config.leaseTakeoverMillis(), heldLeases, messages, dialect, writeGate);
        JdbcSharedStateRepository sharedState = new JdbcSharedStateRepository(
                () -> dataSource, executor, dialect, config.serverId(), writeGate);
        DatabaseMaintenance maintenance = new DatabaseMaintenance(
                () -> dataSource, dialect, engine, config, writeGate);
        ScheduledExecutorService leaseScheduler = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "emaki-db-lease");
            thread.setDaemon(true);
            return thread;
        });
        DatabaseService service = new DatabaseService(config, dataSource, executor, leaseScheduler,
                repository, lease, sharedState, maintenance, writeGate, heldLeases, messageProvider, dialect);
        leaseScheduler.scheduleAtFixedRate(service::renewHeldLeases,
                config.leaseHeartbeatMillis(), config.leaseHeartbeatMillis(), TimeUnit.MILLISECONDS);
        return service;
    }

    public PlayerDomainRepository repository() {
        return repository;
    }

    public PlayerDataLease lease() {
        return lease;
    }

    public SharedStateRepository sharedState() {
        return sharedState;
    }

    public DatabaseMaintenance maintenance() {
        return maintenance;
    }

    public DatabaseConfig config() {
        return config;
    }

    public SchemaDialect schemaDialect() {
        return schemaDialect;
    }

    public ReadonlyQuery readonlyQuery() {
        return readonlyQuery;
    }

    public SchemaMigrations schemaMigrations() {
        return schemaMigrations;
    }

    public TableWriter tableWriter() {
        return tableWriter;
    }

    public void close() {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5L);
        boolean interrupted = false;
        try (dataSource) {
            leaseScheduler.shutdownNow();
            int rejectedReleases = 0;
            RuntimeException firstRejection = null;
            for (UUID player : heldLeases.toArray(UUID[]::new)) {
                try {
                    lease.release(player);
                } catch (RuntimeException exception) {
                    rejectedReleases++;
                    if (firstRejection == null) {
                        firstRejection = exception;
                    }
                }
            }
            executor.shutdown();
            boolean drained;
            try {
                drained = awaitTermination(executor, deadline) && awaitTermination(leaseScheduler, deadline);
            } catch (InterruptedException exception) {
                interrupted = true;
                drained = false;
            }
            int queuedTasks = executor instanceof ThreadPoolExecutor pool ? pool.getQueue().size() : -1;
            if (!drained && queuedTasks == 0) {
                executor.shutdownNow();
            }
            int unreleased = heldLeases.size();
            if (!drained || rejectedReleases > 0 || unreleased > 0) {
                throw new IllegalStateException("drained=" + drained + ", interrupted=" + interrupted
                        + ", executorTerminated=" + executor.isTerminated() + ", heartbeatTerminated=" + leaseScheduler.isTerminated()
                        + ", queuedTasks=" + queuedTasks + ", rejectedReleases=" + rejectedReleases
                        + ", unreleasedLeases=" + unreleased, firstRejection);
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static boolean awaitTermination(ExecutorService service, long deadline) throws InterruptedException {
        return service.awaitTermination(Math.max(0L, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
    }

    private void renewHeldLeases() {
        if (heldLeases.isEmpty()) {
            return;
        }
        long until = System.currentTimeMillis() + config.leaseTtlMillis();
        int failed = 0;
        SQLException firstFailure = null;
        for (UUID player : heldLeases) {
            if (leaseScheduler.isShutdown()) {
                break;
            }
            boolean lost;
            try (SingleWriterGate.Scope ignored = writeGate.enter();
                    Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement(
                            "UPDATE emaki_data_lease SET lease_until = ? WHERE player_uuid = ? AND server_id = ?")) {
                statement.setLong(1, until);
                statement.setBytes(2, UuidBytes.toBytes(player));
                statement.setString(3, config.serverId());
                lost = statement.executeUpdate() == 0 && heldLeases.remove(player);
            } catch (SQLException exception) {
                failed++;
                if (firstFailure == null) {
                    firstFailure = exception;
                }
                continue;
            }
            if (lost) {
                warn("console.database_lease_lost", Map.of("player", String.valueOf(player)));
            }
        }
        if (firstFailure != null) {
            String state = firstFailure.getSQLState();
            warn("console.database_lease_renew_failed", Map.of("count", failed,
                    "state", state == null ? "-" : state, "code", firstFailure.getErrorCode()));
        }
    }

    private void warn(String key, Map<String, ?> replacements) {
        MessageAccess messages = messageProvider == null ? null : messageProvider.messageService();
        if (messages != null) {
            messages.warning(LogTag.PERSISTENCE, key, replacements);
        }
    }
}
