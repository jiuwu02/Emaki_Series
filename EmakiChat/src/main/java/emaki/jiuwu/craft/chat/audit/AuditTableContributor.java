package emaki.jiuwu.craft.chat.audit;

import java.util.ArrayList;
import java.util.List;

import emaki.jiuwu.craft.corelib.api.data.SchemaDialect;
import emaki.jiuwu.craft.corelib.api.data.SchemaMigrationContributor;
import emaki.jiuwu.craft.corelib.api.data.SchemaMigrationStep;

public final class AuditTableContributor implements SchemaMigrationContributor {

    public static final List<String> TABLES = List.of(
            "emaki_chat_audit_l1", "emaki_chat_audit_l2", "emaki_chat_audit_l3", "emaki_chat_audit_l4");

    @Override
    public String module() {
        return "emakichat";
    }

    @Override
    public List<SchemaMigrationStep> steps(SchemaDialect dialect) {
        List<SchemaMigrationStep> steps = new ArrayList<>();
        addTable(steps, dialect, "emaki_chat_audit_l1", new String[][]{
                {"idx_l1_time", "occurred_at"}, {"idx_l1_target", "target, occurred_at"}});
        addTable(steps, dialect, "emaki_chat_audit_l2", new String[][]{
                {"idx_l2_time", "occurred_at"}, {"idx_l2_actor", "actor, occurred_at"}});
        addTable(steps, dialect, "emaki_chat_audit_l3", new String[][]{
                {"idx_l3_time", "occurred_at"}, {"idx_l3_sender", "actor, occurred_at"},
                {"idx_l3_receiver", "target, occurred_at"}});
        addTable(steps, dialect, "emaki_chat_audit_l4", new String[][]{
                {"idx_l4_time", "occurred_at"}, {"idx_l4_actor", "actor, occurred_at"}});
        return steps;
    }

    private static void addTable(List<SchemaMigrationStep> steps, SchemaDialect dialect,
            String table, String[][] indexes) {
        StringBuilder ddl = new StringBuilder();
        ddl.append("CREATE TABLE IF NOT EXISTS ").append(table).append(" (")
                .append("id BIGINT NOT NULL PRIMARY KEY, ")
                .append("occurred_at BIGINT NOT NULL, ")
                .append("actor VARCHAR(36) NOT NULL, ")
                .append("target VARCHAR(64) NOT NULL, ")
                .append("type VARCHAR(64) NOT NULL, ")
                .append("detail TEXT NOT NULL, ")
                .append("content_ref VARCHAR(32) NOT NULL");
        List<SchemaMigrationStep> standalone = new ArrayList<>();
        for (String[] index : indexes) {
            String inline = dialect.inlineIndex(index[0], index[1]);
            if (inline != null && !inline.isBlank()) {
                if (!inline.startsWith(",")) {
                    ddl.append(", ");
                }
                ddl.append(inline);
            }
            String indexDdl = dialect.indexDdl(table, index[0], index[1]);
            if (indexDdl != null && !indexDdl.isBlank()) {
                standalone.add(new SchemaMigrationStep("emakichat:" + index[0], indexDdl));
            }
        }
        ddl.append(")").append(dialect.tableOptions());
        steps.add(new SchemaMigrationStep("emakichat:" + table, ddl.toString()));
        steps.addAll(standalone);
    }
}
