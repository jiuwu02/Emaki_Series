package emaki.jiuwu.craft.chat.audit;

public record AuditRecord(long id, String layer, String type, long occurredAt,
        String actor, String target, String detail, String contentRef) {

    public AuditRecord {
        layer = layer == null ? "L1" : layer;
        type = type == null ? "unknown" : type;
        actor = actor == null ? "system" : actor;
        target = target == null ? "" : target;
        detail = detail == null ? "" : detail;
        contentRef = contentRef == null ? "" : contentRef;
    }
}
