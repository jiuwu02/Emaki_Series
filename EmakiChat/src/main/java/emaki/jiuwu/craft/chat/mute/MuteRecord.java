package emaki.jiuwu.craft.chat.mute;

import java.util.UUID;

public record MuteRecord(String id, UUID playerId, String playerName, String scopeType, String scopeChannel,
        UUID issuedBy, String issuedByName, long issuedAt, long expiresAt, String reason) {

    public MuteRecord {
        playerName = playerName == null || playerName.isBlank() ? playerId.toString() : playerName;
        scopeType = scopeType == null ? "global" : scopeType;
        scopeChannel = scopeChannel == null ? "" : scopeChannel;
        issuedByName = issuedByName == null ? "system" : issuedByName;
        reason = reason == null ? "" : reason;
    }

    public boolean permanent() {
        return expiresAt <= 0;
    }

    public boolean expiredAt(long now) {
        return !permanent() && expiresAt <= now;
    }

    public String scopeKey() {
        return "channel".equals(scopeType) ? "channel:" + scopeChannel : "global";
    }

    public String remaining(long now) {
        if (permanent()) {
            return "perm";
        }
        return emaki.jiuwu.craft.chat.config.DurationParser.format(Math.max(1, (expiresAt - now) / 1000));
    }
}
