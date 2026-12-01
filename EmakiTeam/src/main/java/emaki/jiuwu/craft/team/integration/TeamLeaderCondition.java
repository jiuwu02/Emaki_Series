package emaki.jiuwu.craft.team.integration;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.corelib.api.action.CoreActionSubject;
import emaki.jiuwu.craft.corelib.api.action.CoreStageContext;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetCondition;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetConditionArguments;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetOutcome;
import emaki.jiuwu.craft.team.api.TeamSnapshot;

public final class TeamLeaderCondition implements CoreTargetCondition {

    @Override
    public @NotNull String id() {
        return "team_leader";
    }

    @Override
    public @NotNull String description() {
        return "候选目标是其队伍队长.";
    }

    @Override
    public @NotNull CoreTargetOutcome test(@NotNull CoreActionSubject subject,
            @NotNull CoreStageContext context,
            @NotNull CoreTargetConditionArguments arguments) {
        Player candidate = TeamLookup.playerOf(subject);
        if (candidate == null) {
            return CoreTargetOutcome.UNKNOWN;
        }
        TeamSnapshot snapshot = TeamLookup.snapshotOf(candidate.getUniqueId());
        if (snapshot == null) {
            return CoreTargetOutcome.UNKNOWN;
        }
        if (snapshot.isEmpty()) {
            return CoreTargetOutcome.FAIL;
        }
        return snapshot.leaderId().equals(candidate.getUniqueId())
                ? CoreTargetOutcome.PASS
                : CoreTargetOutcome.FAIL;
    }
}
