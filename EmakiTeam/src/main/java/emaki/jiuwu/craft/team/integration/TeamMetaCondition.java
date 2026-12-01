package emaki.jiuwu.craft.team.integration;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.team.api.TeamSnapshot;
import io.lumine.mythic.api.adapters.AbstractEntity;
import io.lumine.mythic.api.skills.SkillCaster;
import io.lumine.mythic.api.skills.SkillMetadata;
import io.lumine.mythic.api.skills.conditions.ISkillMetaComparisonCondition;

final class TeamMetaCondition implements ISkillMetaComparisonCondition {

    private final boolean same;

    TeamMetaCondition(boolean same) {
        this.same = same;
    }

    @Override
    public boolean check(SkillMetadata metadata, AbstractEntity candidate) {
        SkillCaster caster = metadata == null ? null : metadata.getCaster();
        AbstractEntity casterEntity = caster == null ? null : caster.getEntity();
        if (casterEntity == null) {
            return !same;
        }
        Player anchor = TeamLookup.anchorOf(casterEntity.getBukkitEntity());
        if (anchor == null) {
            return !same;
        }
        TeamSnapshot casterTeam = TeamLookup.snapshotOf(anchor.getUniqueId());
        if (casterTeam == null || casterTeam.isEmpty()) {
            return !same;
        }
        Entity bukkitCandidate = candidate == null ? null : candidate.getBukkitEntity();
        if (!(bukkitCandidate instanceof Player candidatePlayer)) {
            return !same;
        }
        TeamSnapshot candidateTeam = TeamLookup.snapshotOf(candidatePlayer.getUniqueId());
        boolean sameTeam = candidateTeam != null && !candidateTeam.isEmpty()
                && candidateTeam.teamId().equals(casterTeam.teamId());
        return sameTeam == same;
    }
}
