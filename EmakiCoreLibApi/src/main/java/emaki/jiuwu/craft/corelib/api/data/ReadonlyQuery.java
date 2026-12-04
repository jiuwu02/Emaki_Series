package emaki.jiuwu.craft.corelib.api.data;

import java.util.List;
import java.util.Map;

/**
 * Read-only query surface over CoreLib's shared database.
 *
 * <p>Deliberately narrow: it executes only {@code SELECT} / {@code SHOW} statements through a
 * parameterized statement and never hands out a raw {@code Connection}, so a caller cannot run DDL,
 * mutate rows, or hold connections. Use {@link PlayerDomainRepository} / {@link SharedStateRepository}
 * for writes and {@link SchemaMigrationContributor} for schema changes.</p>
 *
 * <p>Obtain the active instance from CoreLib's service registry
 * ({@code coreLib.getService(ReadonlyQuery.class)}).</p>
 */
public interface ReadonlyQuery {

    /**
     * Runs a read-only query and returns the rows.
     *
     * @param sql    a {@code SELECT} / {@code SHOW} statement with {@code ?} placeholders; any
     *               statement that is not read-only is rejected before execution
     * @param params positional parameter values
     * @return one map per row (column label to value), in result order; never {@code null}
     * @throws IllegalArgumentException if {@code sql} is not a read-only statement
     */
    List<Map<String, Object>> query(String sql, Object... params);
}
