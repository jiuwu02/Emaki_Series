package emaki.jiuwu.craft.team.api;

import java.util.List;
import java.util.UUID;

/**
 * Immutable snapshot over one team.
 *
 * <p>Snapshots are pure memory views: reading them never touches disk and the
 * member list is immutable. {@link #empty()} stands for "player has no team"
 * and is returned instead of a failure code by query calls.
 *
 * @param teamId the team's unique id
 * @param name the team name
 * @param leaderId the current leader's player id
 * @param maxMembers the effective member limit; {@code 0} means unlimited
 * @param joinMode the join policy chosen by the leader
 * @param version the monotonically increasing team version
 * @param members the immutable member list
 */
public record TeamSnapshot(UUID teamId, String name, UUID leaderId, int maxMembers,
        TeamJoinMode joinMode, long version, List<TeamMemberView> members) {

    private static final TeamSnapshot EMPTY =
            new TeamSnapshot(new UUID(0L, 0L), "", new UUID(0L, 0L), 0, TeamJoinMode.APPLY, 0L, List.of());

    /**
     * {@return the shared empty snapshot} used when a player has no team or a
     * team does not exist
     */
    public static TeamSnapshot empty() {
        return EMPTY;
    }

    /**
     * {@return whether this snapshot represents no team}
     */
    public boolean isEmpty() {
        return members.isEmpty();
    }
}
