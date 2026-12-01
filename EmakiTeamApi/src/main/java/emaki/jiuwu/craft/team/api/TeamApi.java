package emaki.jiuwu.craft.team.api;

import java.util.List;
import java.util.UUID;

/**
 * Full write contract for team state.
 *
 * <p>Every write takes an explicit caller identity and is judged against that
 * caller's permissions and team role. Writes are accepted synchronously and
 * return the accepted outcome; persistence happens asynchronously, so a
 * successful return does not mean the change is on disk. Concurrent writes to
 * the same team are guarded by the team version: a mismatch answers
 * {@link TeamErrorCodes#STALE_SNAPSHOT} and the caller should retry.
 */
public interface TeamApi {

    /**
     * Creates a team and makes the caller its leader.
     *
     * @param caller the acting player
     * @param name the requested team name
     * @return the created team snapshot, or a failure code
     */
    Result<TeamSnapshot> createTeam(UUID caller, String name);

    /**
     * Invites a player into the caller's team.
     *
     * @param caller the acting player, must be allowed to invite
     * @param target the invited player
     * @return the caller's team snapshot, or a failure code
     */
    Result<TeamSnapshot> invite(UUID caller, UUID target);

    /**
     * Accepts a pending invite.
     *
     * @param player the acting player
     * @param inviter the inviter to accept, or {@code null} when only one invite is pending
     * @return the joined team snapshot, or a failure code
     */
    Result<TeamSnapshot> acceptInvite(UUID player, UUID inviter);

    /**
     * Denies a pending invite.
     *
     * @param player the acting player
     * @param inviter the inviter to deny, or {@code null} when only one invite is pending
     * @return success, or a failure code
     */
    Result<Void> denyInvite(UUID player, UUID inviter);

    /**
     * Submits a join application to a team.
     *
     * @param player the acting player
     * @param teamName the target team name
     * @return success, or a failure code
     */
    Result<Void> applyToTeam(UUID player, String teamName);

    /**
     * Approves a pending join application.
     *
     * @param caller the acting player, must be allowed to approve
     * @param target the applying player
     * @return the caller's team snapshot, or a failure code
     */
    Result<TeamSnapshot> approveApply(UUID caller, UUID target);

    /**
     * Rejects a pending join application.
     *
     * @param caller the acting player, must be allowed to approve
     * @param target the applying player
     * @return success, or a failure code
     */
    Result<Void> rejectApply(UUID caller, UUID target);

    /**
     * Joins an open team directly.
     *
     * @param player the acting player
     * @param teamName the target team name
     * @return the joined team snapshot, or a failure code
     */
    Result<TeamSnapshot> joinOpenTeam(UUID player, String teamName);

    /**
     * Removes the player from their team; leadership transfers per the
     * configured leave policy when the leader leaves.
     *
     * @param player the acting player
     * @return success, or a failure code
     */
    Result<Void> leaveTeam(UUID player);

    /**
     * Removes a member from the caller's team.
     *
     * @param caller the acting player, must outrank the target
     * @param target the removed member
     * @return success, or a failure code
     */
    Result<Void> kick(UUID caller, UUID target);

    /**
     * Transfers leadership to another member.
     *
     * @param caller the acting leader
     * @param target the member receiving leadership
     * @return the updated team snapshot, or a failure code
     */
    Result<TeamSnapshot> transferLeadership(UUID caller, UUID target);

    /**
     * Disbands the caller's team.
     *
     * @param caller the acting leader
     * @param confirmed whether the caller passed the explicit confirmation
     * @return success, or a failure code
     */
    Result<Void> disband(UUID caller, boolean confirmed);

    /**
     * Changes the team join mode.
     *
     * @param caller the acting leader
     * @param mode the new join mode
     * @return success, or a failure code
     */
    Result<Void> setJoinMode(UUID caller, TeamJoinMode mode);

    /**
     * Chooses whether inviting is leader-only or open to all members.
     *
     * @param caller the acting leader
     * @param allMembers {@code true} to allow every member to invite
     * @return success, or a failure code
     */
    Result<Void> setInvitePermission(UUID caller, boolean allMembers);

    /**
     * Chooses whether reverse teleport is leader-only or open to all members.
     *
     * @param caller the acting leader
     * @param allMembers {@code true} to allow every member to start reverse teleports
     * @return success, or a failure code
     */
    Result<Void> setTeleportPermission(UUID caller, boolean allMembers);

    /**
     * Reassigns a member's configured role.
     *
     * @param caller the acting leader
     * @param target the member receiving the role
     * @param roleId a role id defined in the configuration
     * @return success, or a failure code
     */
    Result<Void> setRole(UUID caller, UUID target, String roleId);

    /**
     * Enables or disables the built-in team chat channel for the team.
     *
     * @param caller the acting leader
     * @param enabled the new switch state
     * @return success, or a failure code
     */
    Result<Void> setChatEnabled(UUID caller, boolean enabled);

    /**
     * Enables or disables team bonuses for the team.
     *
     * @param caller the acting leader
     * @param enabled the new switch state
     * @return success, or a failure code
     */
    Result<Void> setBonusEnabled(UUID caller, boolean enabled);

    /**
     * Changes the leader-chosen team display name.
     *
     * @param caller the acting leader
     * @param displayName the new display name; plain text, tags are stripped
     * @return success, or a failure code
     */
    Result<Void> setDisplayName(UUID caller, String displayName);

    /**
     * System-level join used by integrations such as dungeon matchmaking: adds
     * a player to a team without an invite or confirmation flow. The call is
     * idempotent for a player already in that team.
     *
     * @param teamId the target team
     * @param player the player to add
     * @param playerName the player's current name
     * @return the updated team snapshot, or a failure code
     */
    Result<TeamSnapshot> forceAddMember(UUID teamId, UUID player, String playerName);

    /**
     * System-level disband used by integrations: disbands the team and returns
     * its member ids so the caller can redistribute them.
     *
     * @param teamId the target team
     * @return the member id list of the disbanded team, or a failure code
     */
    Result<List<UUID>> forceDisband(UUID teamId);

    /**
     * Adds contribution points to a player's membership in their current team.
     *
     * <p>System-level write for gameplay integrations such as dungeon or quest
     * rewards. The amount may be negative to deduct points; the stored total
     * never drops below zero. No permission gate applies beyond team membership.
     *
     * @param player the member receiving the contribution change
     * @param amount signed number of contribution points to add
     * @return success, or a failure code
     */
    Result<Void> addContribution(UUID player, long amount);
}
