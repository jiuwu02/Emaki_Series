package emaki.jiuwu.craft.team.integration;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.team.api.TeamMemberView;
import emaki.jiuwu.craft.team.api.TeamSnapshot;
import emaki.jiuwu.craft.team.config.AppConfig;
import io.lumine.mythic.api.adapters.AbstractEntity;
import io.lumine.mythic.api.skills.SkillCaster;
import io.lumine.mythic.api.skills.SkillMetadata;
import io.lumine.mythic.api.skills.targeters.IEntityTargeter;
import io.lumine.mythic.bukkit.BukkitAdapter;

public final class TeamMembersTargeter implements IEntityTargeter {

    private final Supplier<AppConfig.MythicTargeterSection> config;

    public TeamMembersTargeter(Supplier<AppConfig.MythicTargeterSection> config) {
        this.config = config;
    }

    @Override
    public Collection<AbstractEntity> getEntities(SkillMetadata metadata) {
        SkillCaster caster = metadata == null ? null : metadata.getCaster();
        AbstractEntity casterEntity = caster == null ? null : caster.getEntity();
        if (casterEntity == null) {
            return List.of();
        }
        AppConfig.MythicTargeterSection section = config.get();
        Entity bukkitCaster = casterEntity.getBukkitEntity();
        Player player = TeamLookup.anchorOf(bukkitCaster);
        if (player == null) {
            return section.fallbackSelf() ? List.of(casterEntity) : List.of();
        }
        TeamSnapshot snapshot = TeamLookup.snapshotOf(player.getUniqueId());
        if (snapshot == null || snapshot.isEmpty()) {
            return section.fallbackSelf() ? List.of(casterEntity) : List.of();
        }
        List<AbstractEntity> targets = new ArrayList<>();
        for (TeamMemberView member : TeamLookup.ordered(snapshot)) {
            if (!section.includeSelf() && bukkitCaster instanceof Player
                    && member.playerId().equals(player.getUniqueId())) {
                continue;
            }
            Player target = Bukkit.getPlayer(member.playerId());
            if (target == null) {
                continue;
            }
            if (target.getGameMode() == GameMode.SPECTATOR) {
                continue;
            }
            if (section.aliveOnly() && target.isDead()) {
                continue;
            }
            if (section.maxDistance() > 0 && !withinDistance(player, target, section.maxDistance())) {
                continue;
            }
            targets.add(BukkitAdapter.adapt((Entity) target));
        }
        return List.copyOf(targets);
    }

    private static boolean withinDistance(Player caster, Player target, int maxDistance) {
        Location from = caster.getLocation();
        Location to = target.getWorld() == null ? null : target.getLocation();
        if (to == null || from.getWorld() == null || !from.getWorld().equals(to.getWorld())) {
            return false;
        }
        return from.distanceSquared(to) <= (double) maxDistance * maxDistance;
    }
}
