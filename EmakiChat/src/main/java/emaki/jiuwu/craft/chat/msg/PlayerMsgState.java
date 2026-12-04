package emaki.jiuwu.craft.chat.msg;

import java.util.Set;
import java.util.UUID;

/**
 * 玩家私聊状态 (FR-35 至 FR-37): 最近回复对象、忽略名单、私聊接收开关。
 *
 * <p>持久化经 CoreLib 数据库 (domain {@code emakichat_msg}), 重启后回复指向不丢 (FR-35)、
 * 忽略名单保持 (FR-36)、隐私开关保持 (FR-37)。</p>
 *
 * @param playerId       玩家 UUID
 * @param lastReply      最近一次私聊对端 UUID; 无为 {@code null} (FR-35 重启后不丢)
 * @param ignored        忽略名单; 名单内双向不可达 (FR-36)
 * @param receiveEnabled 是否接收私聊 ({@code false} 为隐私开关关闭, FR-37)
 */
public record PlayerMsgState(UUID playerId, UUID lastReply, Set<UUID> ignored, boolean receiveEnabled) {

    public PlayerMsgState {
        ignored = ignored == null ? Set.of() : Set.copyOf(ignored);
    }

    /** 切换最近回复对象后的新状态。 */
    public PlayerMsgState withLastReply(UUID target) {
        return new PlayerMsgState(playerId, target, ignored, receiveEnabled);
    }

    /** 返回忽略名单增删后的新状态。 */
    public PlayerMsgState withIgnoreToggled(UUID target) {
        java.util.HashSet<UUID> next = new java.util.HashSet<>(ignored);
        if (!next.add(target)) {
            next.remove(target);
        }
        return new PlayerMsgState(playerId, lastReply, next, receiveEnabled);
    }

    /** 返回接收开关翻转后的新状态。 */
    public PlayerMsgState withReceiveToggled() {
        return new PlayerMsgState(playerId, lastReply, ignored, !receiveEnabled);
    }
}
