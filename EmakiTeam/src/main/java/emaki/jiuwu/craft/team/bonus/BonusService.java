package emaki.jiuwu.craft.team.bonus;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.team.config.AppConfig;
import emaki.jiuwu.craft.team.domain.TeamRecord;
import emaki.jiuwu.craft.team.registry.TeamRegistry;

public final class BonusService {

    private final Supplier<AppConfig> config;
    private final TeamRegistry registry;
    private final Map<UUID, CachedBonus> cache = new ConcurrentHashMap<>();

    public BonusService(Supplier<AppConfig> config, TeamRegistry registry) {
        this.config = config;
        this.registry = registry;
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
        CachedBonus cached = cache.get(player);
        if (cached != null && cached.teamId().equals(team.id()) && cached.version() == team.version()) {
            return cached.view();
        }
        Set<String> scenes = activeScenes(player);
        BonusView view = buildView(cfg, scenes);
        cache.put(player, new CachedBonus(team.id(), team.version(), view));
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
        Set<String> active = new HashSet<>();
        for (Map.Entry<String, AppConfig.SceneSection> entry : config.get().bonus().scenes().entrySet()) {
            for (String candidate : entry.getValue().worlds()) {
                if (candidate.equals("*") || candidate.equalsIgnoreCase(world)) {
                    active.add(entry.getKey());
                    break;
                }
            }
        }
        return active;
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
                drop.applyToMythic(), drop.applyToEmakiMobs());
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

    private record CachedBonus(UUID teamId, long version, BonusView view) {
    }
}
