package emaki.jiuwu.craft.team.integration;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.corelib.api.action.builtin.BaseSource;
import emaki.jiuwu.craft.corelib.api.action.CoreActionExecutionDomain;
import emaki.jiuwu.craft.corelib.api.action.CoreActionSubject;
import emaki.jiuwu.craft.corelib.api.action.CoreResolvedArguments;
import emaki.jiuwu.craft.corelib.api.action.CoreSourceResult;
import emaki.jiuwu.craft.corelib.api.action.CoreStageContext;
import emaki.jiuwu.craft.team.api.TeamMemberView;
import emaki.jiuwu.craft.team.api.TeamSnapshot;

public final class TeamMembersSource extends BaseSource {

    public TeamMembersSource() {
        super("team_members", "施法者队伍的在线成员.", CoreActionExecutionDomain.SERVER_GLOBAL);
    }

    @Override
    public @NotNull CoreSourceResult select(@NotNull CoreStageContext context,
            @NotNull CoreResolvedArguments arguments) {
        Player caster = TeamLookup.playerOf(context.caster());
        if (caster == null) {
            return CoreSourceResult.empty("action.source.team_members.no_caster");
        }
        TeamSnapshot snapshot = TeamLookup.snapshotOf(caster.getUniqueId());
        if (snapshot == null || snapshot.isEmpty()) {
            return CoreSourceResult.empty("action.source.team_members.no_team");
        }
        List<CoreActionSubject> subjects = new ArrayList<>();
        for (TeamMemberView member : TeamLookup.ordered(snapshot)) {
            Player player = Bukkit.getPlayer(member.playerId());
            if (player != null) {
                subjects.add(CoreActionSubject.of(player));
            }
        }
        return subjects.isEmpty()
                ? CoreSourceResult.empty("action.source.team_members.no_match")
                : CoreSourceResult.selected(subjects);
    }
}
