package emaki.jiuwu.craft.team.api;

import java.util.UUID;

/**
 * Immutable view over one team's settings.
 *
 * @param teamId the team's unique id
 * @param displayName the leader-chosen display name; empty when unset
 * @param chatEnabled whether the built-in team chat channel is enabled
 * @param bonusEnabled whether team bonuses apply to this team
 * @param joinMode the join policy chosen by the leader
 * @param inviteAll whether every member may invite
 * @param teleportAll whether every member may start reverse teleports
 */
public record TeamSettingsView(UUID teamId, String displayName, boolean chatEnabled, boolean bonusEnabled,
        TeamJoinMode joinMode, boolean inviteAll, boolean teleportAll) {
}
