package emaki.jiuwu.craft.corelib.api.data;

/**
 * Registration surface for module-contributed schema migrations.
 *
 * <p>CoreLib's own tables migrate through a fixed append-only chain that modules never touch. A
 * module that needs extra tables registers a {@link SchemaMigrationContributor} here; CoreLib then
 * applies that module's steps at most once (keyed by {@link SchemaMigrationStep#id()}). Registration
 * is idempotent and independent of the core chain, so it is safe to call from plugin startup.</p>
 *
 * <p>Obtain the active instance from CoreLib's service registry
 * ({@code coreLib.getService(SchemaMigrations.class)}).</p>
 */
public interface SchemaMigrations {

    /**
     * Applies the contributor's pending steps (idempotent). Already-applied step ids are skipped.
     *
     * @param contributor the module contributing schema steps; must not be {@code null}
     */
    void register(SchemaMigrationContributor contributor);
}
