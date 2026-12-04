package emaki.jiuwu.craft.chat.audit;

import java.util.ArrayList;
import java.util.List;

import emaki.jiuwu.craft.corelib.api.data.SchemaDialect;
import emaki.jiuwu.craft.corelib.api.data.SchemaMigrationContributor;
import emaki.jiuwu.craft.corelib.api.data.SchemaMigrationStep;

/**
 * 审计四表建表迁移 (3.7 / M4-A1): 四张独立表按层留存, 各自带时间与归属索引。
 *
 * <p>四层留存期不同, 清理条件与索引需求不同, 因此是四张表而非一张表加 type 列
 * (3.7)。{@code content_ref} 为逻辑引用 (L2 指向 L4 的 {@code id}), 不建物理外键 ——
 * L4 被独立清理时禁止级联 (6.3)。步骤均为幂等 DDL ({@code CREATE TABLE/INDEX IF NOT EXISTS}),
 * 追加式登记在 {@code emaki_module_schema}, 不触碰核心 9 步迁移链 (R-12)。</p>
 *
 * <p>UUID 类标识列存文本 ({@code VARCHAR}) 而非二进制 UUID: 审计的 actor/target 可能是
 * {@code system}/{@code console} 等非 UUID 标识, 文本形态可直接按玩家字符串检索 (FR-28)。</p>
 */
public final class AuditTableContributor implements SchemaMigrationContributor {

    /** 四层表名 (L3 私聊随 M3 接入, 一并建表)。 */
    public static final List<String> TABLES = List.of(
            "emaki_chat_audit_l1", "emaki_chat_audit_l2", "emaki_chat_audit_l3", "emaki_chat_audit_l4");

    @Override
    public String module() {
        return "emakichat";
    }

    @Override
    public List<SchemaMigrationStep> steps(SchemaDialect dialect) {
        List<SchemaMigrationStep> steps = new ArrayList<>();
        // 每层列一致: id(应用分配序列号, 补写幂等) / occurred_at / actor / target / type / detail / content_ref
        addTable(steps, dialect, "emaki_chat_audit_l1", new String[][]{
                {"idx_l1_time", "occurred_at"}, {"idx_l1_target", "target, occurred_at"}});
        addTable(steps, dialect, "emaki_chat_audit_l2", new String[][]{
                {"idx_l2_time", "occurred_at"}, {"idx_l2_actor", "actor, occurred_at"}});
        // L3: actor=sender, target=receiver (3.7 sender/receiver 双索引)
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
            // MySQL 系内联进 CREATE TABLE (片段自带前导逗号); 其余方言生成独立 CREATE INDEX 步骤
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
