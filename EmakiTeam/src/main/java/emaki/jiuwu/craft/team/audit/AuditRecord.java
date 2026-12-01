package emaki.jiuwu.craft.team.audit;

import java.util.UUID;

public record AuditRecord(String id, UUID teamId, UUID operator, String operatorName, String action,
        String target, String detail, long time, String result) {
}
