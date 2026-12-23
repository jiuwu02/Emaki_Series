package emaki.jiuwu.craft.corelib.api.db;
import emaki.jiuwu.craft.corelib.api.db.DatabaseDialect;

import emaki.jiuwu.craft.corelib.api.data.SchemaDialect;

@Deprecated(forRemoval = false)
public final class SchemaDialectBridge implements SchemaDialect {

    private final DatabaseDialect dialect;

    public SchemaDialectBridge(DatabaseDialect dialect) {
        this.dialect = dialect;
    }

    @Override
    public String engineName() {
        return dialect.engine().name();
    }

    @Override
    public boolean mysqlFamily() {
        return dialect.mysqlFamily();
    }

    @Override
    public String uuidType() {
        return dialect.uuidType();
    }

    @Override
    public String payloadType() {
        return dialect.payloadType();
    }

    @Override
    public String valueType() {
        return dialect.valueType();
    }

    @Override
    public String tableOptions() {
        return dialect.tableOptions();
    }

    @Override
    public String inlineIndex(String name, String columns) {
        return dialect.inlineIndex(name, columns);
    }

    @Override
    public String indexDdl(String table, String name, String columns) {
        return dialect.indexDdl(table, name, columns);
    }

    @Override
    public String autoIncrementColumn(String name) {
        return dialect.autoIncrementColumn(name);
    }

    @Override
    public String autoIncrementUniqueKey(String name, String column) {
        return dialect.autoIncrementUniqueKey(name, column);
    }

    @Override
    public String sharedStateKey() {
        return dialect.sharedStateKey();
    }

    @Override
    public String insertIgnoreStart() {
        return dialect.insertIgnoreStart();
    }

    @Override
    public String insertIgnoreTail() {
        return dialect.insertIgnoreTail();
    }

    @Override
    public String upsertTail(String table, String primaryKeyColumns, String assignments) {
        return dialect.upsertTail(table, primaryKeyColumns, assignments);
    }

    @Override
    public String excluded(String column) {
        return dialect.excluded(column);
    }

    @Override
    public String lockTail() {
        return dialect.lockTail();
    }

    @Override
    public String maxExpr(String left, String right) {
        return dialect.maxExpr(left, right);
    }
}
