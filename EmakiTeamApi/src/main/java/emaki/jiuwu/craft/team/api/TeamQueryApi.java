package emaki.jiuwu.craft.team.api;

import java.util.List;
import java.util.UUID;

/**
 * Read-only team queries backed by the in-memory snapshot cache.
 *
 * <p>Every method is a pure memory read: no disk IO, no blocking, safe from any
 * thread. A missing team or a player without a team answers an empty snapshot
 * or an empty list instead of a failure code.
 */
public interface TeamQueryApi {

    /**
     * Reads the team snapshot of one player.
     *
     * @param player player UUID; must not be {@code null}
     * @return the team snapshot, or {@link TeamSnapshot#empty()} when the player has no team
     */
    TeamSnapshot snapshotOf(UUID player);

    /**
     * Reads one team snapshot by team id.
     *
     * @param teamId team UUID
     * @return the team snapshot, or {@link TeamSnapshot#empty()} when the team does not exist
     */
    TeamSnapshot snapshotById(UUID teamId);

    /**
     * Lists every member of one team.
     *
     * @param teamId team UUID
     * @return the immutable member list, possibly empty
     */
    List<TeamMemberView> membersOf(UUID teamId);

    /**
     * Lists the online members of one team.
     *
     * @param teamId team UUID
     * @return the immutable online member list, possibly empty
     */
    List<TeamMemberView> onlineMembersOf(UUID teamId);

    /**
     * Lists the online members of the given player's team.
     *
     * @param player player UUID
     * @return the immutable online member list, possibly empty
     */
    List<TeamMemberView> onlineMembersOfPlayer(UUID player);

    /**
     * Reads the settings of one team.
     *
     * @param teamId team UUID
     * @return the settings view, or {@code null} when the team does not exist
     */
    TeamSettingsView settingsOf(UUID teamId);

    /**
     * Reads the configured role id of one player.
     *
     * @param player player UUID
     * @return the role id, or an empty string when the player has no team
     */
    String roleOf(UUID player);
}
