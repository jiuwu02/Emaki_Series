package emaki.jiuwu.craft.team.bonus;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.team.log.TeamLogTag;
import emaki.jiuwu.craft.team.config.AppConfig;
import emaki.jiuwu.craft.team.domain.TeamRecord;
import emaki.jiuwu.craft.team.registry.TeamRegistry;

public final class BonusService {

    private final Supplier<AppConfig> config;
    private final TeamRegistry registry;
    private final CombatTracker combat;
    private final MessageService messages;
    private final Map<UUID, CachedBonus> cache = new ConcurrentHashMap<>();
    private final Set<String> unknownRegionWarned = ConcurrentHashMap.newKeySet();

    public BonusService(Supplier<AppConfig> config, TeamRegistry registry, CombatTracker combat,
            MessageService messages) {
        this.config = config;
        this.registry = registry;
        this.combat = combat;
        this.messages = messages;
    }

    public BonusView bonusFor(UUID player) {
        AppConfig cfg = config.get();
        if (!cfg.bonus().enabled()) {
            return BonusView.empty();
        }
        TeamRecord team = registry.teamOf(player);
        if (team == null || !team.bonusEnabled()) {
            return BonusView.empty();
        }
        Set<String> scenes = activeScenes(player);
        CachedBonus cached = cache.get(player);
        if (cached != null && cached.teamId().equals(team.id()) && cached.version() == team.version()
                && cached.scenes().equals(scenes)) {
            return cached.view();
        }
        BonusView view = buildView(cfg, scenes);
        cache.put(player, new CachedBonus(team.id(), team.version(), scenes, view));
        return view;
    }

    public void invalidate(UUID player) {
        cache.remove(player);
    }

    public void clearCache() {
        cache.clear();
    }

    public Set<String> activeScenes(UUID player) {
        Player online = Bukkit.getPlayer(player);
        if (online == null) {
            return Set.of();
        }
        String world = online.getWorld().getName();
        boolean inCombat = combat.inCombat(player);
        AppConfig.BonusSection bonus = config.get().bonus();
        Set<String> active = new HashSet<>();
        for (Map.Entry<String, AppConfig.SceneSection> entry : bonus.scenes().entrySet()) {
            AppConfig.SceneSection scene = entry.getValue();
            if (!worldMatches(scene.worlds(), world)) {
                continue;
            }
            if (!regionMatches(bonus.regions(), scene.regions(), online)) {
                continue;
            }
            if (!combatMatches(scene.combat(), inCombat)) {
                continue;
            }
            active.add(entry.getKey());
        }
        return active;
    }

    private static boolean worldMatches(List<String> worlds, String world) {
        for (String candidate : worlds) {
            if (candidate.equals("*") || candidate.equalsIgnoreCase(world)) {
                return true;
            }
        }
        return false;
    }

    private boolean regionMatches(Map<String, AppConfig.RegionBox> regions, List<String> keys, Player player) {
        if (keys.isEmpty()) {
            return true;
        }
        for (String key : keys) {
            AppConfig.RegionBox box = regions.get(key);
            if (box == null) {
                if (unknownRegionWarned.add(key)) {
                    messages.warning(TeamLogTag.BONUS, "console.unknown_scene_region", Map.of("region", key));
                }
                return true;
            }
            if (box.contains(player.getWorld().getName(), player.getLocation().getX(),
                    player.getLocation().getY(), player.getLocation().getZ())) {
                return true;
            }
        }
        return false;
    }

    private static boolean combatMatches(String combat, boolean inCombat) {
        return switch (combat == null ? "any" : combat.toLowerCase(Locale.ROOT)) {
            case "in" -> inCombat;
            case "out" -> !inCombat;
            default -> true;
        };
    }

    private BonusView buildView(AppConfig cfg, Set<String> scenes) {
        AppConfig.BonusSection bonus = cfg.bonus();
        List<AppConfig.AttributeBonus> attributes = new ArrayList<>();
        for (AppConfig.AttributeBonus attribute : bonus.attributes().values()) {
            if (applies(attribute.scenes(), scenes)) {
                attributes.add(attribute);
            }
        }
        double expMultiplier = applies(bonus.exp().scenes(), scenes) ? bonus.exp().multiplier() : 1.0D;
        AppConfig.DropBonus drop = bonus.drop();
        boolean dropActive = applies(drop.scenes(), scenes);
        return new BonusView(List.copyOf(attributes), expMultiplier, bonus.exp().capPerGain(),
                dropActive ? drop.quantityMultiplier() : 1.0D,
                dropActive ? drop.chanceBonus() : 0.0D,
                drop.maxStacks(), drop.maxQuantityPerStack(), drop.multipliers(),
                drop.applyToMythic(), drop.applyToEmakiMobs(), drop.emakimobsTakeover());
    }

    private static boolean applies(List<String> boundScenes, Set<String> activeScenes) {
        return boundScenes.isEmpty() || !java.util.Collections.disjoint(boundScenes, activeScenes);
    }

    public static int scaleQuantity(int quantity, double multiplier, int maxPerStack) {
        long scaled = (long) Math.floor(quantity * multiplier);
        if (scaled <= 0L) {
            return 0;
        }
        if (maxPerStack > 0 && scaled > maxPerStack) {
            return maxPerStack;
        }
        return (int) Math.min(scaled, Integer.MAX_VALUE);
    }

    private record CachedBonus(UUID teamId, long version, Set<String> scenes, BonusView view) {
    }
}
