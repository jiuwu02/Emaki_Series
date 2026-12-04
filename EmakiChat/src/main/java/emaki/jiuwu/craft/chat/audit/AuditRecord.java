package emaki.jiuwu.craft.chat.audit;

/**
 * 一条结构化审计记录 (FR-27)。
 *
 * <p>四层留存中的三层在 M2 产生: {@code L1} 管理动作 (禁言、频道变更), {@code L2} 审核拦截
 * (违禁词命中与处置), {@code L4} 公屏原文 (频道消息正文)。{@code L3} 私聊随 M3 接入。
 * 记录只追加不修改, 纠错以追加新记录实现 (6.3 审计不可变)。</p>
 *
 * @param id         全局递增序列号, 断盘补写时用于定位与去重
 * @param layer      留存层: {@code L1} / {@code L2} / {@code L3} / {@code L4}
 * @param type       事件类型, 如 {@code mute.apply} / {@code filter.hit} / {@code chat.message}
 * @param occurredAt 发生时刻 (epoch millis)
 * @param actor      触发者 (玩家 UUID 或 {@code system})
 * @param target     目标对象 (玩家 UUID / 频道 id / 词条, 视事件类型而定)
 * @param detail     事件描述 (SEC-04: 不得包含 IP 与凭据)
 * @param contentRef 逻辑内容引用; L2 指向对应 L4 记录的 {@code id}, 其余层留空
 */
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
