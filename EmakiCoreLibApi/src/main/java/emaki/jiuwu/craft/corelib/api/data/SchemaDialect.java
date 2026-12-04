package emaki.jiuwu.craft.corelib.api.data;

/**
 * Cross-database DDL / SQL dialect capability exposed to plugin modules.
 *
 * <p>CoreLib keeps the concrete engine implementation internal; this interface down-levels the
 * dialect so a module can generate engine-correct {@code CREATE TABLE} / index / upsert SQL for
 * tables it declares through {@link SchemaMigrationContributor}. Methods return SQL fragments, not
 * full statements, so a module composes its own DDL while staying portable across MySQL / MariaDB /
 * PostgreSQL / SQLite.</p>
 *
 * <p>Obtain the active instance from CoreLib's service registry
 * ({@code coreLib.getService(SchemaDialect.class)}); never construct one directly.</p>
 */
public interface SchemaDialect {

    /** {@return the engine identifier, e.g. {@code MYSQL}, {@code POSTGRES}, {@code SQLITE}} */
    String engineName();

    /** {@return whether the engine is in the MySQL family (MySQL / MariaDB)} */
    boolean mysqlFamily();

    /** {@return the column type used to store a player UUID} */
    String uuidType();

    /** {@return the column type used to store an opaque binary payload} */
    String payloadType();

    /** {@return the column type used to store a large text value} */
    String valueType();

    /** {@return the trailing table options appended to a {@code CREATE TABLE}, or empty} */
    String tableOptions();

    /**
     * Inline index clause for MySQL-family engines, empty for engines that need a separate
     * {@link #indexDdl} instead.
     */
    String inlineIndex(String name, String columns);

    /** Standalone {@code CREATE INDEX IF NOT EXISTS} statement, or empty when inlined. */
    String indexDdl(String table, String name, String columns);

    /** Auto-increment column definition for the engine. */
    String autoIncrementColumn(String name);

    /** Unique-key clause for an auto-increment column, or empty when not needed. */
    String autoIncrementUniqueKey(String name, String column);

    /** Primary/unique key clause for the shared-state (namespace, key) pair. */
    String sharedStateKey();

    /** {@code INSERT IGNORE} (MySQL) or plain {@code INSERT} prefix. */
    String insertIgnoreStart();

    /** Tail that turns an insert into a no-op on conflict, or empty for MySQL. */
    String insertIgnoreTail();

    /** Tail that turns an insert into an upsert against the given primary key columns. */
    String upsertTail(String table, String primaryKeyColumns, String assignments);

    /** Reference to the value a conflicting row would have inserted (for upsert assignments). */
    String excluded(String column);

    /** Row-lock tail ({@code FOR UPDATE}) or empty for SQLite. */
    String lockTail();

    /** Element-wise {@code MAX} expression across two operands. */
    String maxExpr(String left, String right);
}
