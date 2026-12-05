package emaki.jiuwu.craft.chat.audit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import emaki.jiuwu.craft.chat.config.AppConfig;
import emaki.jiuwu.craft.corelib.api.data.ReadonlyQuery;
import emaki.jiuwu.craft.corelib.api.data.TableWriter;

public final class RetentionCleaner {

    private final ReadonlyQuery query;
    private final TableWriter writer;
    private final AuditService audit;
    private final Supplier<AppConfig> config;

    public RetentionCleaner(ReadonlyQuery query, TableWriter writer, AuditService audit,
            Supplier<AppConfig> config) {
        this.query = query;
        this.writer = writer;
        this.audit = audit;
        this.config = config;
    }

    public int cleanLayer(String layer, int tableLayer) {
        Map<String, Integer> retention = config.get().audit().retention();
        Integer days = retention.get(layer);
        if (days == null || days <= 0) {
            return 0;
        }
        long threshold = System.currentTimeMillis() - days * 24L * 3600 * 1000;
        String table = "emaki_chat_audit_l" + tableLayer;
        int batchSize = Math.max(1, config.get().audit().batchSize());
        int total = 0;
        while (true) {
            List<Map<String, Object>> rows;
            try {
                rows = query.query(
                        "SELECT id FROM " + table + " WHERE occurred_at < ? ORDER BY id LIMIT " + batchSize,
                        threshold);
            } catch (Throwable exception) {
                audit.logL1("audit.clean_failed", "system", table, String.valueOf(exception.getMessage()));
                return -1;
            }
            if (rows.isEmpty()) {
                return total;
            }
            List<Object> ids = new ArrayList<>(rows.size());
            StringBuilder placeholders = new StringBuilder();
            for (int index = 0; index < rows.size(); index++) {
                ids.add(rows.get(index).get("id"));
                if (index > 0) {
                    placeholders.append(',');
                }
                placeholders.append('?');
            }
            audit.logL1("audit.clean", "system", table,
                    "清理 " + rows.size() + " 条 (阈值 " + threshold + ")");
            try {
                List<Object[]> batchParams = new ArrayList<>(1);
                batchParams.add(ids.toArray());
                int deleted = writer.executeBatch(
                        "DELETE FROM " + table + " WHERE id IN (" + placeholders + ")", batchParams).join();
                total += deleted;
            } catch (Throwable exception) {
                audit.logL1("audit.clean_failed", "system", table, String.valueOf(exception.getMessage()));
                return -1;
            }
            if (rows.size() < batchSize) {
                return total;
            }
        }
    }

    public Map<String, Integer> cleanAll() {
        Map<String, Integer> result = new LinkedHashMap<>();
        result.put("l1", cleanLayer("l1", 1));
        result.put("l2", cleanLayer("l2", 2));
        result.put("l3", cleanLayer("l3", 3));
        result.put("l4", cleanLayer("l4", 4));
        return result;
    }
}
