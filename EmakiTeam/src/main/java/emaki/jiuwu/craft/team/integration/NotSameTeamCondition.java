package emaki.jiuwu.craft.team.integration;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.corelib.api.action.CoreActionSubject;
import emaki.jiuwu.craft.corelib.api.action.CoreStageContext;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetCondition;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetConditionArguments;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetOutcome;
import emaki.jiuwu.craft.team.api.TeamSnapshot;

public final class NotSameTeamCondition implements CoreTargetCondition {

    @Override
    public @NotNull String id() {
        return "not_same_team";
    }

    @Override
    public @NotNull String description() {
        return "候选目标与施法者不属于同一队伍 (队伍成员作为忽略目标).";
    }

    @Override
    public @NotNull CoreTargetOutcome test(@NotNull CoreActionSubject subject,
            @NotNull CoreStageContext context,
            @NotNull CoreTargetConditionArguments arguments) {
        Player caster = TeamLookup.playerOf(context.caster());
        if (caster == null) {
            return CoreTargetOutcome.UNKNOWN;
        }
        Player candidate = TeamLookup.playerOf(subject);
        if (candidate == null) {
            return CoreTargetOutcome.PASS;
        }
        TeamSnapshot casterTeam = TeamLookup.snapshotOf(caster.getUniqueId());
        if (casterTeam == null) {
            return CoreTargetOutcome.UNKNOWN;
        }
        if (casterTeam.isEmpty()) {
            return CoreTargetOutcome.PASS;
        }
        TeamSnapshot candidateTeam = TeamLookup.snapshotOf(candidate.getUniqueId());
        if (candidateTeam == null) {
            return CoreTargetOutcome.UNKNOWN;
        }
        return candidateTeam.teamId().equals(casterTeam.teamId())
                ? CoreTargetOutcome.FAIL
                : CoreTargetOutcome.PASS;
    }
}
