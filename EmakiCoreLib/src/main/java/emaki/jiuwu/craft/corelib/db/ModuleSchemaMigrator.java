package emaki.jiuwu.craft.corelib.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import javax.sql.DataSource;

import emaki.jiuwu.craft.corelib.api.data.SchemaDialect;
import emaki.jiuwu.craft.corelib.api.data.SchemaMigrationContributor;
import emaki.jiuwu.craft.corelib.api.data.SchemaMigrationStep;
import emaki.jiuwu.craft.corelib.api.data.SchemaMigrations;

/**
 * Applies module-contributed schema steps, tracked independently of CoreLib's core migration chain.
 *
 * <p>The core chain ({@code emaki_schema_version}) is intentionally left untouched so existing
 * databases keep migrating exactly as before. Module steps are recorded by their stable id in a
 * separate {@code emaki_module_schema} table and applied at most once, so re-registering is
 * idempotent and step order across modules never renumbers the core chain.</p>
 */
final class ModuleSchemaMigrator implements SchemaMigrations {

    private final Supplier<? extends DataSource> dataSource;
    private final SchemaDialect dialect;
    private final SingleWriterGate writeGate;
    private final Object lock = new Object();

    ModuleSchemaMigrator(Supplier<? extends DataSource> dataSource, SchemaDialect dialect, SingleWriterGate writeGate) {
        this.dataSource = dataSource;
        this.dialect = dialect;
        this.writeGate = writeGate;
    }

    @Override
    public void register(SchemaMigrationContributor contributor) {
        if (contributor == null) {
            return;
        }
        List<SchemaMigrationStep> steps = contributor.steps(dialect);
        if (steps.isEmpty()) {
            return;
        }
        synchronized (lock) {
            try (Connection connection = dataSource.get().getConnection()) {
                ensureTrackingTable(connection);
                Set<String> applied = appliedIds(connection);
                for (SchemaMigrationStep step : steps) {
                    if (applied.contains(step.id())) {
                        continue;
                    }
                    apply(connection, contributor.module(), step);
                    applied.add(step.id());
                }
            } catch (SQLException exception) {
                throw new IllegalStateException("模块 schema 迁移失败 (" + contributor.module() + "): "
                        + exception.getMessage(), exception);
            }
        }
    }

    private void ensureTrackingTable(Connection connection) throws SQLException {
        try (SingleWriterGate.Scope ignored = writeGate.enter();
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS emaki_module_schema (step_id VARCHAR(128) PRIMARY KEY, module VARCHAR(64) NOT NULL, applied_at BIGINT NOT NULL)"
                    + dialect.tableOptions());
        }
    }

    private Set<String> appliedIds(Connection connection) throws SQLException {
        Set<String> applied = new HashSet<>();
        try (Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery("SELECT step_id FROM emaki_module_schema")) {
            while (resultSet.next()) {
                applied.add(resultSet.getString(1));
            }
        }
        return applied;
    }

    private void apply(Connection connection, String module, SchemaMigrationStep step) throws SQLException {
        boolean previousAutoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try (SingleWriterGate.Scope ignored = writeGate.enter()) {
            try (Statement statement = connection.createStatement()) {
                statement.execute(step.ddl());
            }
            try (PreparedStatement statement = connection
                    .prepareStatement("INSERT INTO emaki_module_schema (step_id, module, applied_at) VALUES (?, ?, ?)")) {
                statement.setString(1, step.id());
                statement.setString(2, module);
                statement.setLong(3, System.currentTimeMillis());
                statement.executeUpdate();
            }
            connection.commit();
        } catch (SQLException exception) {
            connection.rollback();
            throw exception;
        } finally {
            connection.setAutoCommit(previousAutoCommit);
        }
    }
}
