package emaki.jiuwu.craft.chat.audit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import emaki.jiuwu.craft.chat.config.AppConfig;
import emaki.jiuwu.craft.corelib.api.data.ReadonlyQuery;
import emaki.jiuwu.craft.corelib.api.data.TableWriter;

/**
 * 审计留存清理 (FR-29 / M4-A2): 四层独立时钟, 批量删除, 先记后删, 失败整批不删。
 *
 * <p>每层独立运行互不级联 (3.6/3.7 四张表独立): 单层失败只影响该层本轮, 其余层照常。
 * 流程: 先 SELECT 到期 id 批 → 写清理审计 (先记后删) → DELETE 该批; DELETE 失败则该批
 * 一条不删并停止该层本轮 (批量 IN 天然原子, 失败整批回滚)。只删到期记录:
 * {@code occurred_at < now - 留存天数}。</p>
 */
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

    /**
     * 清理一层的到期记录 (定时器每层独立调用)。
     *
     * @param layer      层名 {@code l1}/{@code l2}/{@code l3}/{@code l4}
     * @param tableLayer 表名后缀 ({@code 1} 至 {@code 4})
     * @return 本轮删除的记录数; 负数表示中途失败已停止
     */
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
                // 查询失败 (表损坏/不可达) 同样整批不删并停止该层, 其余层不受影响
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
            // 先记后删: 清理动作先写审计, 再执行删除
            audit.logL1("audit.clean", "system", table,
                    "清理 " + rows.size() + " 条 (阈值 " + threshold + ")");
            try {
                List<Object[]> batchParams = new ArrayList<>(1);
                batchParams.add(ids.toArray());
                int deleted = writer.executeBatch(
                        "DELETE FROM " + table + " WHERE id IN (" + placeholders + ")", batchParams).join();
                total += deleted;
            } catch (Throwable exception) {
                // 失败整批不删, 停止该层本轮 (其余层不受影响)
                audit.logL1("audit.clean_failed", "system", table, String.valueOf(exception.getMessage()));
                return -1;
            }
            if (rows.size() < batchSize) {
                return total;
            }
        }
    }

    /** 四层默认清理入口 (供调度按层分发)。 */
    public Map<String, Integer> cleanAll() {
        Map<String, Integer> result = new LinkedHashMap<>();
        result.put("l1", cleanLayer("l1", 1));
        result.put("l2", cleanLayer("l2", 2));
        result.put("l3", cleanLayer("l3", 3));
        result.put("l4", cleanLayer("l4", 4));
        return result;
    }
}
