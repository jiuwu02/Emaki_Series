package emaki.jiuwu.craft.chat.state;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 玩家频道状态：当前频道 + 已关闭接收的频道集合。
 *
 * <p>不可变记录，变更以整体替换方式更新并落库；按玩家粒度持有，任何线程可无锁读取当前快照。</p>
 */
public record PlayerChannelState(UUID player, String currentChannel, Set<String> hiddenChannels) {

    public PlayerChannelState {
        hiddenChannels = hiddenChannels == null ? Set.of() : Set.copyOf(hiddenChannels);
    }

    /** 该频道是否已被玩家关闭接收。 */
    public boolean hidden(String channel) {
        return hiddenChannels.contains(channel);
    }

    /** 返回切换到指定当前频道后的新状态。 */
    public PlayerChannelState withCurrentChannel(String channel) {
        return new PlayerChannelState(player, channel, hiddenChannels);
    }

    /** 返回翻转指定频道接收开关后的新状态。 */
    public PlayerChannelState withHiddenToggled(String channel) {
        Set<String> next = new HashSet<>(hiddenChannels);
        if (!next.remove(channel)) {
            next.add(channel);
        }
        return new PlayerChannelState(player, currentChannel, next);
    }
}
