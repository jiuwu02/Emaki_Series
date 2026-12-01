package emaki.jiuwu.craft.team.bonus;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.projectiles.ProjectileSource;

import emaki.jiuwu.craft.corelib.EmakiCoreLibPlugin;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.integration.MythicMobBridge;
import emaki.jiuwu.craft.team.service.TeamService;

public final class TeamDropListener implements Listener {

    private static final long ATTRIBUTION_WINDOW_MILLIS = 5000L;

    private final Plugin plugin;
    private final BonusService bonuses;
    private final TeamService teams;
    private final Map<UUID, DamageRecord> lastDamagers = new ConcurrentHashMap<>();
    private final java.util.Set<UUID> settled = ConcurrentHashMap.newKeySet();

    public TeamDropListener(Plugin plugin, BonusService bonuses, TeamService teams) {
        this.plugin = plugin;
        this.bonuses = bonuses;
        this.teams = teams;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof LivingEntity)) {
            return;
        }
        Player damager = playerOf(event.getDamager());
        if (damager != null) {
            lastDamagers.put(event.getEntity().getUniqueId(),
                    new DamageRecord(damager.getUniqueId(), System.currentTimeMillis()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (!settled.add(entity.getUniqueId())) {
            return;
        }
        lastDamagers.remove(entity.getUniqueId());
        Player killer = resolveKiller(entity);
        if (killer == null) {
            return;
        }
        if (!(entity instanceof Player) && !(entity instanceof org.bukkit.entity.ArmorStand)) {
            teams.applyKillContribution(killer.getUniqueId());
        }
        BonusView view = bonuses.bonusFor(killer.getUniqueId());
        if (view.isEmpty()) {
            return;
        }
        String source = detectSource(entity);
        if ("mythic".equals(source) && !view.applyToMythic()) {
            return;
        }
        if ("emakimobs".equals(source) && (view.emakimobsTakeover() || !view.applyToEmakiMobs())) {
            return;
        }
        double multiplier = view.dropQuantityMultiplier()
                * view.dropMultipliers().getOrDefault(source, 1.0D);
        if (multiplier <= 0.0D) {
            event.getDrops().clear();
            return;
        }
        applyBonus(event.getDrops(), multiplier, view);
    }

    private void applyBonus(List<ItemStack> drops, double multiplier, BonusView view) {
        List<ItemStack> result = new ArrayList<>(drops.size());
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (ItemStack drop : drops) {
            if (drop == null || drop.getType() == Material.AIR || drop.getAmount() <= 0) {
                continue;
            }
            boolean stackable = drop.getMaxStackSize() > 1;
            if (stackable) {
                int scaled = BonusService.scaleQuantity(drop.getAmount(), multiplier, view.dropMaxQuantity());
                if (scaled <= 0) {
                    continue;
                }
                drop.setAmount(scaled);
            } else if (view.dropChanceBonus() > 0.0D && random.nextDouble() < view.dropChanceBonus()) {
                result.add(drop.clone());
            }
            result.add(drop);
            if (view.dropMaxStacks() > 0 && result.size() >= view.dropMaxStacks()) {
                break;
            }
        }
        drops.clear();
        drops.addAll(result);
    }

    private Player resolveKiller(LivingEntity entity) {
        Player killer = entity.getKiller();
        if (killer != null) {
            return killer;
        }
        DamageRecord record = lastDamagers.get(entity.getUniqueId());
        if (record == null || System.currentTimeMillis() - record.time() > ATTRIBUTION_WINDOW_MILLIS) {
            return null;
        }
        return plugin.getServer().getPlayer(record.playerId());
    }

    private String detectSource(LivingEntity entity) {
        MythicMobBridge bridge = mythicBridge();
        if (bridge != null && bridge.snapshot(entity) != null) {
            return "mythic";
        }
        for (org.bukkit.NamespacedKey key : entity.getPersistentDataContainer().getKeys()) {
            if ("mob_id".equals(key.getKey())) {
                return "emakimobs";
            }
        }
        return "vanilla";
    }

    private MythicMobBridge mythicBridge() {
        try {
            return EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class).getService(MythicMobBridge.class);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private Player playerOf(org.bukkit.entity.Entity entity) {
        if (entity instanceof Player player) {
            return player;
        }
        if (entity instanceof Projectile projectile) {
            ProjectileSource shooter = projectile.getShooter();
            if (shooter instanceof Player player) {
                return player;
            }
        }
        return null;
    }

    private record DamageRecord(UUID playerId, long time) {
    }
}
