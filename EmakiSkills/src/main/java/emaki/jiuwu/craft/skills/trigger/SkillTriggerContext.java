package emaki.jiuwu.craft.skills.trigger;

import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerHandler;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.log.LogTags;

public final class SkillTriggerContext {

    private final CoreTriggerHandler.CoreTriggerContext source;
    private final Player player;

    private SkillTriggerContext(CoreTriggerHandler.CoreTriggerContext source, Player player) {
        this.source = source;
        this.player = player;
    }

    public static SkillTriggerContext of(CoreTriggerHandler.CoreTriggerContext source, Player player) {
        return new SkillTriggerContext(source, player);
    }

    public static SkillTriggerContext empty() {
        return new SkillTriggerContext(null, null);
    }

    public String triggerId() {
        return source == null ? "" : source.triggerId();
    }

    public Player player() {
        return player;
    }

    public UUID playerId() {
        return source == null ? null : source.playerId();
    }

    public Entity targetEntity() {
        UUID targetId = source == null ? null : source.targetId();
        return targetId == null ? null : Bukkit.getEntity(targetId);
    }

    public Location targetLocation() {
        if (source == null) {
            return null;
        }
        Entity entity = targetEntity();
        if (entity != null) {
            return entity.getLocation();
        }
        String world = source.variable("world");
        String x = source.variable("x");
        String y = source.variable("y");
        String z = source.variable("z");
        if (world.isEmpty() || x.isEmpty() || y.isEmpty() || z.isEmpty()) {
            return null;
        }
        var bukkitWorld = Bukkit.getWorld(world);
        if (bukkitWorld == null) {
            return null;
        }
        try {
            return new Location(bukkitWorld, Double.parseDouble(x), Double.parseDouble(y), Double.parseDouble(z));
        } catch (NumberFormatException exception) {
            LogTags.send("EmakiSkills", LogTag.TRIGGER, Level.FINE, "trigger.target_location_invalid",
                    Map.of("trigger", triggerId()), exception);
            return null;
        }
    }

    public String variable(String name) {
        return source == null ? "" : source.variable(name);
    }
}
