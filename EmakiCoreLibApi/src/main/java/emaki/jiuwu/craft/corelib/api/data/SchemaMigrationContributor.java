package emaki.jiuwu.craft.corelib.api.data;

import java.util.List;

/**
 * Lets a plugin module declare its own database tables to CoreLib's schema migration runner.
 *
 * <p>CoreLib's own tables migrate through a fixed, append-only chain that module code never
 * touches. A module that needs extra tables implements this interface and registers it with CoreLib
 * (see the {@code SchemaMigrations} service). Each contributed step is applied at most once, keyed
 * by {@link SchemaMigrationStep#id()}; re-registering is idempotent. Steps must be self-contained
 * and idempotent (e.g. {@code CREATE TABLE IF NOT EXISTS}) because they run outside the core
 * transactional chain.</p>
 */
public interface SchemaMigrationContributor {

    /**
     * {@return the stable module key used to group and order this module's contributed steps}
     */
    String module();

    /**
     * Builds this module's migration steps for the active engine.
     *
     * @param dialect the active dialect, for rendering engine-correct DDL
     * @return ordered steps; each step's id must be stable and globally unique
     */
    List<SchemaMigrationStep> steps(SchemaDialect dialect);
}
