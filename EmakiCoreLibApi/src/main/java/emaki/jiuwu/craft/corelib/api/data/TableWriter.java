package emaki.jiuwu.craft.corelib.api.data;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Batch write surface for module-owned tables in the shared database.
 *
 * <p>Complements {@link ReadonlyQuery} (reads), {@link PlayerDomainRepository} /
 * {@link SharedStateRepository} (structured writes) and {@link SchemaMigrationContributor} (DDL):
 * modules that declare their own tables through the migration contributor can insert and delete
 * rows here without ever holding a raw {@code Connection}.</p>
 *
 * <p><strong>Scope:</strong> callers must only touch tables they themselves created through
 * {@link SchemaMigrationContributor}; CoreLib's core tables are out of bounds. Statements are
 * restricted to parameterized {@code INSERT} / {@code DELETE} (no DDL, no {@code UPDATE}, no
 * multi-statement scripts), and every batch runs behind CoreLib's single-writer gate so the
 * write order across modules stays deterministic.</p>
 *
 * <p>Obtain the active instance from CoreLib's service registry
 * ({@code coreLib.getService(TableWriter.class)}).</p>
 */
public interface TableWriter {

    /**
     * Executes one parameterized statement against many rows in a single batch.
     *
     * @param sql    an {@code INSERT} / {@code DELETE} statement with {@code ?} placeholders; any
     *               other statement kind is rejected before execution
     * @param params one parameter array per row, in statement order; must not be {@code null}
     * @return future completing with the total number of affected rows
     * @throws IllegalArgumentException if {@code sql} is not an {@code INSERT}/{@code DELETE} statement
     */
    CompletableFuture<Integer> executeBatch(String sql, List<Object[]> params);
}
