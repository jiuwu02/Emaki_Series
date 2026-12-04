package emaki.jiuwu.craft.chat.mute;

import java.util.UUID;

/**
 * 一条禁言记录 (FR-13 至 FR-17)。
 *
 * <p>作用域两型: {@code global} 全局禁言 (拒绝一切频道发送) 与 {@code channel} 频道级禁言
 * (仅拒绝指定频道, 其他频道正常, FR-15)。同一玩家同一作用域至多一条记录, 重复施加即替换。</p>
 *
 * @param id             记录标识
 * @param playerId       被禁言玩家 UUID
 * @param playerName     被禁言玩家名字 (查询展示用)
 * @param scopeType      作用域: {@code global} / {@code channel}
 * @param scopeChannel   {@code channel} 作用域的目标频道 id, 其他作用域为空串
 * @param issuedBy       施加者 UUID; 系统自动施加为 {@code null}
 * @param issuedByName   施加者名字 (查询展示用)
 * @param issuedAt       施加时刻 (epoch millis)
 * @param expiresAt      到期时刻 (epoch millis); {@code 0} 为永久禁言。到期判定以本字段
 *                       的持久化值为准, 不依赖内存定时器 (6.3), 重启后依旧生效 (FR-14)
 * @param reason         原因
 */
public record MuteRecord(String id, UUID playerId, String playerName, String scopeType, String scopeChannel,
        UUID issuedBy, String issuedByName, long issuedAt, long expiresAt, String reason) {

    public MuteRecord {
        playerName = playerName == null || playerName.isBlank() ? playerId.toString() : playerName;
        scopeType = scopeType == null ? "global" : scopeType;
        scopeChannel = scopeChannel == null ? "" : scopeChannel;
        issuedByName = issuedByName == null ? "system" : issuedByName;
        reason = reason == null ? "" : reason;
    }

    /** {@return 是否永久禁言} */
    public boolean permanent() {
        return expiresAt <= 0;
    }

    /** {@return 在给定时刻是否已过期 (永久禁言永不过期)} */
    public boolean expiredAt(long now) {
        return !permanent() && expiresAt <= now;
    }

    /** {@return 作用域键: 全局为 {@code global}, 频道为 {@code channel:<id>}} */
    public String scopeKey() {
        return "channel".equals(scopeType) ? "channel:" + scopeChannel : "global";
    }

    /** {@return 剩余时长文本; 永久为 {@code perm}} */
    public String remaining(long now) {
        if (permanent()) {
            return "perm";
        }
        return emaki.jiuwu.craft.chat.config.DurationParser.format(Math.max(1, (expiresAt - now) / 1000));
    }
}
