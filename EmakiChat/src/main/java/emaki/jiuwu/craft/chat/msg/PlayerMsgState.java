package emaki.jiuwu.craft.chat.msg;

import java.util.Set;
import java.util.UUID;

public record PlayerMsgState(UUID playerId, UUID lastReply, Set<UUID> ignored, boolean receiveEnabled) {

    public PlayerMsgState {
        ignored = ignored == null ? Set.of() : Set.copyOf(ignored);
    }

    public PlayerMsgState withLastReply(UUID target) {
        return new PlayerMsgState(playerId, target, ignored, receiveEnabled);
    }

    public PlayerMsgState withIgnoreToggled(UUID target) {
        java.util.HashSet<UUID> next = new java.util.HashSet<>(ignored);
        if (!next.add(target)) {
            next.remove(target);
        }
        return new PlayerMsgState(playerId, lastReply, next, receiveEnabled);
    }

    public PlayerMsgState withReceiveToggled() {
        return new PlayerMsgState(playerId, lastReply, ignored, !receiveEnabled);
    }
}
