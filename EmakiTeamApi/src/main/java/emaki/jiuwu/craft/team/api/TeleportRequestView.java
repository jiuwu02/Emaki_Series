package emaki.jiuwu.craft.team.api;

import java.util.UUID;

/**
 * Immutable view over one teleport request.
 *
 * @param requestId the request's unique id
 * @param direction the request direction
 * @param from the initiator's player id
 * @param to the receiver's player id
 * @param createdAt epoch milliseconds when the request was created
 * @param expiresAt epoch milliseconds when the request expires
 * @param state the current lifecycle state
 */
public record TeleportRequestView(UUID requestId, TeleportDirection direction, UUID from, UUID to,
        long createdAt, long expiresAt, TeleportRequestState state) {
}
