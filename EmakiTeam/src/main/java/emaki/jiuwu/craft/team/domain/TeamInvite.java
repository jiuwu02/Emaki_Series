package emaki.jiuwu.craft.team.domain;

import java.util.UUID;

public record TeamInvite(UUID id, UUID teamId, UUID from, UUID to, Type type, long createdAt, long expiresAt) {

    public enum Type {
        INVITE,
        APPLY
    }

    public boolean isExpired(long now) {
        return now >= expiresAt;
    }
}
