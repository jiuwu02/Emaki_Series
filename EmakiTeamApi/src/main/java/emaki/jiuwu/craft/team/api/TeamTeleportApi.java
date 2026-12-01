package emaki.jiuwu.craft.team.api;

import java.util.List;
import java.util.UUID;

/**
 * Team teleport contract.
 *
 * <p>This contract only accepts and tracks requests; it never exposes a
 * "teleport to coordinates" entry point. Displacement happens only through a
 * confirmed request, so external plugins cannot bypass confirmation, cooldown
 * or warmup rules. Targets are always members of the requester's team.
 */
public interface TeamTeleportApi {

    /**
     * Requests a forward teleport: {@code from} travels to {@code target}
     * after the target confirms.
     *
     * @param from the requester
     * @param target the target teammate
     * @return the created request, or a failure code
     */
    Result<TeleportRequestView> requestTo(UUID from, UUID target);

    /**
     * Requests a reverse teleport: every other online member of the
     * requester's team is invited to travel to the requester's position.
     *
     * @param from the requester
     * @return one created request per invited member, or a failure code
     */
    Result<List<TeleportRequestView>> requestHere(UUID from);

    /**
     * Confirms a pending teleport request.
     *
     * @param player the confirming player
     * @param requester the request initiator, or {@code null} when only one request is pending
     * @return the confirmed request, or a failure code
     */
    Result<TeleportRequestView> accept(UUID player, UUID requester);

    /**
     * Rejects a pending teleport request.
     *
     * @param player the rejecting player
     * @param requester the request initiator, or {@code null} when only one request is pending
     * @return success, or a failure code
     */
    Result<Void> reject(UUID player, UUID requester);

    /**
     * Cancels a request issued by the caller.
     *
     * @param requestId the request id
     * @param requester the request initiator
     * @return success, or a failure code
     */
    Result<Void> cancel(UUID requestId, UUID requester);

    /**
     * Lists the requests waiting on one player.
     *
     * @param player player UUID
     * @return the pending requests, possibly empty
     */
    List<TeleportRequestView> pendingOf(UUID player);
}
