package emaki.jiuwu.craft.dungeon.flow;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

public final class DeathFacts {

    public static final String CAUSE = "cause";
    public static final String KILLER = "killer";
    public static final String KILLER_TYPE = "killerType";
    public static final String KILLER_MOB_ID = "killerMobId";
    public static final String KILLER_SOURCE = "killerSource";
    public static final String LAST_DAMAGE = "lastDamage";
    public static final String X = "x";
    public static final String Y = "y";
    public static final String Z = "z";
    public static final String WORLD = "world";

    private DeathFacts() {
    }

    public static PlayerStateHook.DeathContext contextOf(Map<String, Object> payload) {
        return new PlayerStateHook.DeathContext(
                EventIngressKeys.player(payload),
                text(payload, CAUSE),
                text(payload, KILLER),
                text(payload, KILLER_TYPE),
                text(payload, KILLER_MOB_ID),
                text(payload, KILLER_SOURCE),
                text(payload, X),
                text(payload, Y),
                text(payload, Z),
                text(payload, WORLD),
                text(payload, LAST_DAMAGE));
    }

    private static String text(Map<String, Object> payload, String key) {
        Object value = payload == null ? null : payload.get(key);
        return value == null ? "" : String.valueOf(value);
    }

    public static String causeOf(EntityDeathEvent event) {
        DamageSource source = event.getDamageSource();
        if (source == null) {
            return "";
        }
        DamageType type = source.getDamageType();
        if (type == null) {
            return "";
        }
        return type.getKey().getKey().toUpperCase(Locale.ROOT);
    }

    public static String killerOf(PlayerDeathEvent event) {
        LivingEntity killer = causeOfDeathKiller(event);
        return killer == null ? "" : killer.getUniqueId().toString();
    }

    public static String killerTypeOf(PlayerDeathEvent event) {
        LivingEntity killer = causeOfDeathKiller(event);
        return killer == null ? "" : killer.getType().name();
    }

    public static String killerMobIdOf(PlayerDeathEvent event) {
        return MobIdentity.killerMobId(causeOfDeathKiller(event));
    }

    public static String killerSourceOf(PlayerDeathEvent event) {
        return MobIdentity.killerSource(causeOfDeathKiller(event));
    }

    public static String lastDamageOf(Player player) {
        double damage = player.getLastDamage();
        return damage <= 0.0D ? "" : String.format(Locale.ROOT, "%.2f", damage);
    }

    public static String killerIdOf(EntityDeathEvent event) {
        LivingEntity killer = event.getEntity().getKiller();
        return killer == null ? "" : killer.getUniqueId().toString();
    }

    public static String killerTypeOf(EntityDeathEvent event) {
        LivingEntity killer = event.getEntity().getKiller();
        return killer == null ? "" : killer.getType().name();
    }

    private static LivingEntity causeOfDeathKiller(PlayerDeathEvent event) {
        DamageSource source = event.getDamageSource();
        if (source == null) {
            return null;
        }
        Entity causing = source.getCausingEntity();
        return causing instanceof LivingEntity living ? living : null;
    }
}
