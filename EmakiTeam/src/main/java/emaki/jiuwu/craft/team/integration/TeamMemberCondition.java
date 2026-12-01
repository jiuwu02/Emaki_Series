package emaki.jiuwu.craft.team.integration;

import java.util.Locale;
import java.util.UUID;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.corelib.api.action.CoreActionSubject;
import emaki.jiuwu.craft.corelib.api.action.CoreStageContext;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetCondition;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetConditionArguments;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetOutcome;
import emaki.jiuwu.craft.team.api.TeamSnapshot;

public final class TeamMemberCondition implements CoreTargetCondition {

    @Override
    public @NotNull String id() {
        return "team_member";
    }

    @Override
    public @NotNull String description() {
        return "候选目标在指定队伍或施法者队伍中.";
    }

    @Override
    public @NotNull CoreTargetOutcome test(@NotNull CoreActionSubject subject,
            @NotNull CoreStageContext context,
            @NotNull CoreTargetConditionArguments arguments) {
        Player candidate = TeamLookup.playerOf(subject);
        if (candidate == null) {
            return CoreTargetOutcome.UNKNOWN;
        }
        String raw = arguments.string("team", "");
        TeamSnapshot expected;
        if (raw.isBlank() || isCasterToken(raw)) {
            Player caster = TeamLookup.playerOf(context.caster());
            if (caster == null) {
                return CoreTargetOutcome.UNKNOWN;
            }
            expected = TeamLookup.snapshotOf(caster.getUniqueId());
        } else {
            UUID teamId = parseTeamId(raw);
            if (teamId == null) {
                return CoreTargetOutcome.UNKNOWN;
            }
            expected = TeamLookup.snapshotById(teamId);
        }
        if (expected == null) {
            return CoreTargetOutcome.UNKNOWN;
        }
        if (expected.isEmpty()) {
            return CoreTargetOutcome.FAIL;
        }
        return TeamLookup.contains(expected, candidate.getUniqueId())
                ? CoreTargetOutcome.PASS
                : CoreTargetOutcome.FAIL;
    }

    private static boolean isCasterToken(String raw) {
        String value = raw.toLowerCase(Locale.ROOT);
        return "caster".equals(value) || "caster_team".equals(value) || "self".equals(value);
    }

    private static UUID parseTeamId(String raw) {
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
