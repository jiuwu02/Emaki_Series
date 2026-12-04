package emaki.jiuwu.craft.chat.audit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import emaki.jiuwu.craft.corelib.api.data.ReadonlyQuery;

/**
 * 审计查询 (FR-28): 按玩家与时间范围检索四层记录 (M4-A3 性能验收见 10 章缺口)。
 *
 * <p>只读经 {@link ReadonlyQuery} (R-13 不绕开单写者门): 每层按归属列 + occurred_at 索引
 * 检索 (3.7 索引设计), 合并后按发生时间倒序返回。L1 查目标/操作者, L2 查操作者,
 * L3 查收发双方, L4 查发言人。</p>
 */
public final class AuditQueryService {

    private static final int MAX_LIMIT = 50;

    private final ReadonlyQuery query;

    public AuditQueryService(ReadonlyQuery query) {
        this.query = query;
    }

    /**
     * 检索玩家相关审计记录。
     *
     * @param playerUuid 玩家 UUID 字符串
     * @param fromMillis 起始时刻 (含), {@code 0} 不限
     * @param toMillis   截止时刻 (含), {@code 0} 不限
     * @param limit      返回上限 (内部截断至 {@value #MAX_LIMIT})
     * @return 按发生时间倒序的记录行
     */
    public List<AuditRow> query(String playerUuid, long fromMillis, long toMillis, int limit) {
        int capped = Math.max(1, Math.min(limit, MAX_LIMIT));
        List<AuditRow> result = new ArrayList<>();
        collect(result, "emaki_chat_audit_l1", "target = ? OR actor = ?", playerUuid, playerUuid, fromMillis, toMillis, capped);
        collect(result, "emaki_chat_audit_l2", "actor = ?", playerUuid, null, fromMillis, toMillis, capped);
        collect(result, "emaki_chat_audit_l3", "actor = ? OR target = ?", playerUuid, playerUuid, fromMillis, toMillis, capped);
        collect(result, "emaki_chat_audit_l4", "actor = ?", playerUuid, null, fromMillis, toMillis, capped);
        result.sort(Comparator.comparingLong(AuditRow::occurredAt).reversed());
        return result.size() > capped ? result.subList(0, capped) : result;
    }

    private void collect(List<AuditRow> out, String table, String condition,
            String paramA, String paramB, long fromMillis, long toMillis, int limit) {
        StringBuilder sql = new StringBuilder();
        sql.append("SELECT id, occurred_at, actor, target, type, detail, content_ref FROM ")
                .append(table).append(" WHERE (").append(condition).append(')');
        List<Object> params = new ArrayList<>();
        params.add(paramA);
        if (paramB != null) {
            params.add(paramB);
        }
        if (fromMillis > 0) {
            sql.append(" AND occurred_at >= ?");
            params.add(fromMillis);
        }
        if (toMillis > 0) {
            sql.append(" AND occurred_at <= ?");
            params.add(toMillis);
        }
        sql.append(" ORDER BY occurred_at DESC LIMIT ").append(limit);
        for (Map<String, Object> row : query.query(sql.toString(), params.toArray())) {
            out.add(new AuditRow(
                    table.substring(table.length() - 2).toUpperCase(),
                    ((Number) row.get("id")).longValue(),
                    ((Number) row.get("occurred_at")).longValue(),
                    String.valueOf(row.get("actor")),
                    String.valueOf(row.get("target")),
                    String.valueOf(row.get("type")),
                    String.valueOf(row.get("detail"))));
        }
    }

    /**
     * 一行审计记录 (查询视图)。
     *
     * @param layer      层名 {@code L1} 至 {@code L4}
     * @param id         序列号
     * @param occurredAt 发生时刻
     * @param actor      操作者
     * @param target     目标
     * @param type       事件类型
     * @param detail     描述
     */
    public record AuditRow(String layer, long id, long occurredAt, String actor, String target,
            String type, String detail) {
    }
}
