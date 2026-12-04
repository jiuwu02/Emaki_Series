package emaki.jiuwu.craft.chat.routing;

import java.util.Set;
import java.util.UUID;

/**
 * 队伍成员查询的可插拔抽象（FR-08 队伍范围）。
 *
 * <p>无队伍插件时使用 {@link #NOOP}（{@code available()} 为 {@code false}），路由层据此把队伍
 * 范围降级为世界范围并告警一次；EmakiTeam 在场时改用其实现（类加载隔离，勿在此文件引用第三方 API）。</p>
 */
public interface TeamLookup {

    /** 无队伍插件时的降级实现：报告不可用，触发降级为世界范围。 */
    TeamLookup NOOP = new TeamLookup() {
        @Override
        public boolean available() {
            return false;
        }

        @Override
        public Set<UUID> teammates(UUID player) {
            return Set.of();
        }
    };

    /** {@return 当前是否有队伍插件提供成员查询} */
    boolean available();

    /**
     * 返回给定玩家所在队伍的在线成员（含自身）。
     *
     * @param player 玩家 UUID
     * @return 在线队友 UUID 集合；不可用时为空
     */
    Set<UUID> teammates(UUID player);
}
