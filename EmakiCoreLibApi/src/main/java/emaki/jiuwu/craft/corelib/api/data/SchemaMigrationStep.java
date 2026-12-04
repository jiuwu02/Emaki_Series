package emaki.jiuwu.craft.corelib.api.data;

/**
 * One module-contributed schema migration step.
 *
 * @param id stable identifier for this step (e.g. {@code "emakichat:audit_l1"}); it is the unit of
 *           applied-tracking, so it must never change once shipped and must be unique across all
 *           modules
 * @param ddl idempotent DDL statement for this step (typically {@code CREATE TABLE IF NOT EXISTS}),
 *            already rendered for the active engine via {@link SchemaDialect}
 */
public record SchemaMigrationStep(String id, String ddl) {

    public SchemaMigrationStep {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("id 不能为空");
        }
        if (ddl == null || ddl.isBlank()) {
            throw new IllegalArgumentException("ddl 不能为空: " + id);
        }
    }
}
