package emaki.jiuwu.craft.mobs.papi;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import com.magmaguy.elitemobs.entitytracker.EntityTracker;

import io.lumine.mythic.bukkit.MythicBukkit;
import net.citizensnpcs.api.CitizensAPI;
import net.kyori.adventure.text.Component;

import emaki.jiuwu.craft.corelib.api.math.Numbers;
import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.corelib.api.placeholder.AbstractEmakiPlaceholderExpansion;
import emaki.jiuwu.craft.mobs.EmakiMobsPlugin;
import emaki.jiuwu.craft.mobs.api.EmakiMobsApi;
import emaki.jiuwu.craft.mobs.api.model.MobDefinition;

public final class MobsPlaceholderExpansion extends AbstractEmakiPlaceholderExpansion implements Listener {

    private static final long TARGET_TTL_MILLIS = 250L;
    private static final long NEARBY_TTL_MILLIS = 500L;
    private static final int TARGET_DISTANCE = 24;
    private static final int NEARBY_RADIUS_LIMIT = 64;
    private static final String NEARBY_PREFIX = "nearby_";
    private static final String VANILLA_SOURCE = "vanilla";
    private static final String MANAGED_SOURCE = "emakimobs";
    private static final String MYTHICMOBS_SOURCE = "mythicmobs";
    private static final String ELITEMOBS_SOURCE = "elitemobs";
    private static final String CITIZENS_SOURCE = "citizens";
    private static final Set<String> TARGET_KEYS = Set.of(
            "target_name",
            "target_id",
            "target_health",
            "target_max_health",
            "target_health_percent",
            "target_source");

    private final Map<UUID, TargetSnapshot> targets = new ConcurrentHashMap<>();
    private final Map<UUID, NearbySnapshot> nearby = new ConcurrentHashMap<>();

    public MobsPlaceholderExpansion(EmakiMobsPlugin plugin) {
        super(plugin);
    }

    @Override
    public String getIdentifier() {
        return "emakimobs";
    }

    @Override
    public String getAuthor() {
        return "JiuWu";
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        if (params == null || player == null || player.getUniqueId() == null) {
            return "";
        }
        String lower = params.toLowerCase(Locale.ROOT);
        if (lower.equals("count")) {
            return String.valueOf(EmakiMobsApi.catalog().registeredIds().size());
        }
        Player online = player.getPlayer();
        if (online == null || !online.isOnline()) {
            forget(player.getUniqueId());
            return "";
        }
        if (lower.startsWith(NEARBY_PREFIX)) {
            return nearbyCount(online, lower.substring(NEARBY_PREFIX.length()));
        }
        if (!TARGET_KEYS.contains(lower)) {
            return "";
        }
        TargetSnapshot snapshot = target(online);
        return switch (lower) {
            case "target_name" -> snapshot.displayName();
            case "target_id" -> snapshot.mobId();
            case "target_health" -> snapshot.healthText();
            case "target_max_health" -> snapshot.maxHealthText();
            case "target_health_percent" -> snapshot.healthPercentText();
            case "target_source" -> snapshot.source();
            default -> "";
        };
    }

    public void clearCaches() {
        targets.clear();
        nearby.clear();
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        forget(event.getPlayer().getUniqueId());
    }

    private void forget(UUID playerId) {
        targets.remove(playerId);
        nearby.remove(playerId);
    }

    private TargetSnapshot target(Player player) {
        UUID playerId = player.getUniqueId();
        long now = System.currentTimeMillis();
        TargetSnapshot cached = targets.get(playerId);
        if (cached != null && now - cached.capturedAt() < TARGET_TTL_MILLIS) {
            return cached;
        }
        TargetSnapshot refreshed = captureTarget(player, now);
        targets.put(playerId, refreshed);
        return refreshed;
    }

    private TargetSnapshot captureTarget(Player player, long now) {
        Entity candidate = player.getTargetEntity(TARGET_DISTANCE);
        if (!(candidate instanceof LivingEntity entity) || candidate instanceof Player
                || !entity.isValid()) {
            return TargetSnapshot.absent(now, "");
        }
        Optional<String> identified = EmakiMobsApi.catalog().identify(entity);
        if (identified.isEmpty()) {
            return TargetSnapshot.absent(now, sourceOf(entity));
        }
        String mobId = identified.get();
        return new TargetSnapshot(now, true, mobId, resolveDisplayName(entity, mobId), MANAGED_SOURCE,
                entity.getHealth(), maxHealthOf(entity));
    }

    private static String sourceOf(LivingEntity entity) {
        if (Bukkit.getPluginManager().isPluginEnabled("MythicMobs") && MythicCalls.present(entity)) {
            return MYTHICMOBS_SOURCE;
        }
        if (Bukkit.getPluginManager().isPluginEnabled("EliteMobs") && EliteMobsCalls.present(entity)) {
            return ELITEMOBS_SOURCE;
        }
        if (Bukkit.getPluginManager().isPluginEnabled("Citizens") && CitizensCalls.present(entity)) {
            return CITIZENS_SOURCE;
        }
        return VANILLA_SOURCE;
    }

    private static double maxHealthOf(LivingEntity entity) {
        AttributeInstance attribute = entity.getAttribute(Attribute.MAX_HEALTH);
        return attribute == null ? 0D : attribute.getValue();
    }

    private String resolveDisplayName(LivingEntity entity, String mobId) {
        Component customName = entity.customName();
        if (customName != null) {
            String plain = MiniMessages.plain(customName);
            if (!plain.isEmpty()) {
                return plain;
            }
        }
        return EmakiMobsApi.catalog().definition(mobId)
                .map(MobDefinition::displayName)
                .map(MiniMessages::plainText)
                .orElse("");
    }

    private String nearbyCount(Player player, String radiusText) {
        Integer radius = Numbers.tryParseInt(radiusText, null);
        if (radius == null || radius <= 0 || radius > NEARBY_RADIUS_LIMIT) {
            return "";
        }
        UUID playerId = player.getUniqueId();
        long now = System.currentTimeMillis();
        NearbySnapshot cached = nearby.get(playerId);
        if (cached != null && cached.radius() == radius && now - cached.capturedAt() < NEARBY_TTL_MILLIS) {
            return cached.count();
        }
        int managed = 0;
        for (LivingEntity entity : player.getLocation().getNearbyLivingEntities(radius)) {
            if (EmakiMobsApi.catalog().identify(entity).isPresent()) {
                managed++;
            }
        }
        String count = String.valueOf(managed);
        nearby.put(playerId, new NearbySnapshot(now, radius, count));
        return count;
    }

    private static String amount(double value) {
        if (Math.abs(value - Math.rint(value)) < 1.0E-9D) {
            return String.valueOf((long) Math.rint(value));
        }
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private record TargetSnapshot(long capturedAt,
            boolean managed,
            String mobId,
            String displayName,
            String source,
            double health,
            double maxHealth) {

        private static TargetSnapshot absent(long capturedAt, String source) {
            return new TargetSnapshot(capturedAt, false, "", "", source, 0D, 0D);
        }

        private String healthText() {
            return managed ? amount(health) : "";
        }

        private String maxHealthText() {
            return managed ? amount(maxHealth) : "";
        }

        private String healthPercentText() {
            if (!managed) {
                return "";
            }
            double percent = maxHealth <= 0D ? 0D : health / maxHealth * 100D;
            return String.format(Locale.ROOT, "%.1f", Numbers.clamp(percent, 0D, 100D));
        }
    }

    private record NearbySnapshot(long capturedAt, int radius, String count) {
    }

    private static final class MythicCalls {

        private static boolean present(LivingEntity entity) {
            try {
                return MythicBukkit.inst().getMobManager().getActiveMob(entity.getUniqueId()).orElse(null) != null;
            } catch (Throwable throwable) {
                return false;
            }
        }
    }

    private static final class EliteMobsCalls {

        private static boolean present(LivingEntity entity) {
            try {
                return EntityTracker.getEliteMobEntity(entity) != null;
            } catch (Throwable throwable) {
                return false;
            }
        }
    }

    private static final class CitizensCalls {

        private static boolean present(LivingEntity entity) {
            try {
                var registry = CitizensAPI.getNPCRegistry();
                return registry != null && registry.isNPC(entity);
            } catch (Throwable throwable) {
                return false;
            }
        }
    }
}
