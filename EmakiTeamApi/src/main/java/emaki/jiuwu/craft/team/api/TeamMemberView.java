package emaki.jiuwu.craft.team.api;

import java.util.UUID;

/**
 * Immutable view over one team member.
 *
 * @param playerId the member's unique id
 * @param name the last known player name
 * @param roleId the configured role identifier
 * @param joinedAt epoch milliseconds when the member joined
 * @param online whether the member is online on this server
 * @param contribution the member's accumulated contribution points
 */
public record TeamMemberView(UUID playerId, String name, String roleId, long joinedAt, boolean online,
        long contribution) {
}
