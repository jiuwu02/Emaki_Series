package emaki.jiuwu.craft.chat.state;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public record PlayerChannelState(UUID player, String currentChannel, Set<String> hiddenChannels) {

    public PlayerChannelState {
        hiddenChannels = hiddenChannels == null ? Set.of() : Set.copyOf(hiddenChannels);
    }

    public boolean hidden(String channel) {
        return hiddenChannels.contains(channel);
    }

    public PlayerChannelState withCurrentChannel(String channel) {
        return new PlayerChannelState(player, channel, hiddenChannels);
    }

    public PlayerChannelState withHiddenToggled(String channel) {
        Set<String> next = new HashSet<>(hiddenChannels);
        if (!next.remove(channel)) {
            next.add(channel);
        }
        return new PlayerChannelState(player, currentChannel, next);
    }
}
