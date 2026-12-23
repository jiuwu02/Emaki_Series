package emaki.jiuwu.craft.corelib.event.gameplay;

import emaki.jiuwu.craft.corelib.api.event.gameplay.BlockBreakGameplayEvent;
import emaki.jiuwu.craft.corelib.api.event.gameplay.BlockPlaceGameplayEvent;
import emaki.jiuwu.craft.corelib.api.event.gameplay.BrewGameplayEvent;
import emaki.jiuwu.craft.corelib.api.event.gameplay.CraftGameplayEvent;
import emaki.jiuwu.craft.corelib.api.event.gameplay.EntityKillEvent;
import emaki.jiuwu.craft.corelib.api.event.gameplay.FishGameplayEvent;
import emaki.jiuwu.craft.corelib.api.event.gameplay.FurnaceExtractGameplayEvent;
import emaki.jiuwu.craft.corelib.api.event.gameplay.MythicKillEvent;
import emaki.jiuwu.craft.corelib.api.event.gameplay.TameGameplayEvent;
import emaki.jiuwu.craft.corelib.api.event.gameplay.GameplayEvent;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BrewingStand;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTameEvent;
import org.bukkit.event.inventory.BrewEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.FurnaceExtractEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.BrewerInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.plugin.Plugin;

import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;

import emaki.jiuwu.craft.corelib.api.CoreLibConfig;
import emaki.jiuwu.craft.corelib.api.integration.MythicMobBridge;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.event.EmakiEventBus;

@Deprecated(forRemoval = false)
public final class GameplayEventPublisher implements Listener {

    private final Plugin plugin;
    private final EmakiScheduling scheduling;
    private final EmakiEventBus eventBus;
    private final Supplier<CoreLibConfig.GameplayEventConfig> configSupplier;
    private final MythicMobBridge mythicMobBridge;

    private final Map<UUID, DamageAttribution> lastDamagers = new ConcurrentHashMap<>();
    private final Map<String, BrewerUser> brewers = new ConcurrentHashMap<>();

    public GameplayEventPublisher(Plugin plugin,
            EmakiScheduling scheduling,
            EmakiEventBus eventBus,
            Supplier<CoreLibConfig.GameplayEventConfig> configSupplier,
            MythicMobBridge mythicMobBridge) {
        this.plugin = plugin;
        this.scheduling = Objects.requireNonNull(scheduling, "scheduling");
        this.eventBus = eventBus;
        this.configSupplier = configSupplier;
        this.mythicMobBridge = Objects.requireNonNull(mythicMobBridge, "mythicMobBridge");
    }

    private CoreLibConfig.GameplayEventConfig config() {
        CoreLibConfig.GameplayEventConfig config = configSupplier.get();
        return config == null ? CoreLibConfig.GameplayEventConfig.defaults() : config;
    }

    private boolean disabled() {
        return !config().enabled();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (disabled() || !(event.getEntity() instanceof LivingEntity)) {
            return;
        }
        Player player = playerDamager(event.getDamager());
        if (player != null) {
            lastDamagers.put(event.getEntity().getUniqueId(),
                    new DamageAttribution(player.getUniqueId(), System.currentTimeMillis()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        DamageAttribution attribution = lastDamagers.remove(entity.getUniqueId());
        if (disabled()) {
            return;
        }
        Player killer = entity.getKiller();
        boolean directKill = killer != null;
        if (killer == null && attribution != null
                && System.currentTimeMillis() - attribution.time() <= config().lastDamagerExpireTicks() * 50L) {
            killer = plugin.getServer().getPlayer(attribution.playerId());
        }
        if (killer == null) {
            return;
        }
        eventBus.publish(new EntityKillEvent(killer, entity, directKill));
        MythicMobBridge.MythicMobSnapshot snapshot = mythicMobBridge.snapshot(entity);
        if (snapshot != null) {
            eventBus.publish(new MythicKillEvent(killer, entity, snapshot.mobId(), snapshot.level()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntityRemove(EntityRemoveFromWorldEvent event) {
        lastDamagers.remove(event.getEntity().getUniqueId());
    }

    private Player playerDamager(Entity damager) {
        if (damager instanceof Player player) {
            return player;
        }
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player player) {
            return player;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (disabled()) {
            return;
        }
        eventBus.publish(new BlockPlaceGameplayEvent(event.getPlayer(), event.getBlockPlaced()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (disabled()) {
            return;
        }
        Block block = event.getBlock();
        eventBus.publish(new BlockBreakGameplayEvent(event.getPlayer(), block, isMature(block)));
    }

    private boolean isMature(Block block) {
        return block.getBlockData() instanceof Ageable ageable && ageable.getAge() >= ageable.getMaximumAge();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (disabled() || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        ItemStack result = event.getRecipe() == null ? null : event.getRecipe().getResult();
        if (result == null || result.getType().isAir()) {
            return;
        }
        eventBus.publish(new CraftGameplayEvent(player, result));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFurnaceExtract(FurnaceExtractEvent event) {
        if (disabled()) {
            return;
        }
        int amount = event.getItemAmount();
        ItemStack result = new ItemStack(event.getItemType(), Math.max(1, amount));
        eventBus.publish(new FurnaceExtractGameplayEvent(event.getPlayer(), result, amount));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (disabled()) {
            return;
        }
        eventBus.publish(new FishGameplayEvent(event.getPlayer(), event.getState().name()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTame(EntityTameEvent event) {
        if (disabled() || !(event.getOwner() instanceof Player player)) {
            return;
        }
        eventBus.publish(new TameGameplayEvent(player, event.getEntityType()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBrewInventoryOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player && event.getInventory().getType() == InventoryType.BREWING) {
            recordBrewer(event.getInventory().getLocation(), player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBrewInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && event.getInventory().getType() == InventoryType.BREWING) {
            recordBrewer(event.getInventory().getLocation(), player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBrew(BrewEvent event) {
        if (disabled()) {
            return;
        }
        BrewerInventory inventory = event.getContents();
        Location location = inventory.getLocation();
        if (location == null && inventory.getHolder() instanceof BrewingStand stand) {
            location = stand.getLocation();
        }
        if (location == null) {
            return;
        }
        Location brewLocation = location.clone();
        scheduling.runAtLocationLater(plugin, brewLocation, () -> publishBrew(inventory, brewLocation), 1L);
    }

    private void publishBrew(BrewerInventory inventory, Location location) {
        if (inventory == null || location == null) {
            return;
        }
        BrewerUser user = brewers.get(locationKey(location));
        if (user == null) {
            return;
        }
        long ageTicks = Math.max(0L, (System.currentTimeMillis() - user.time()) / 50L);
        if (ageTicks > config().brewAttributionExpireTicks()) {
            return;
        }
        Player player = plugin.getServer().getPlayer(user.uuid());
        if (player == null) {
            return;
        }
        eventBus.publish(new BrewGameplayEvent(player, firstPotionType(inventory.getContents()), ageTicks));
    }

    private void recordBrewer(Location location, Player player) {
        if (location != null && player != null) {
            pruneExpiredBrewers();
            brewers.put(locationKey(location), new BrewerUser(player.getUniqueId(), System.currentTimeMillis()));
        }
    }

    private void pruneExpiredBrewers() {
        if (brewers.isEmpty()) {
            return;
        }
        long expireTicks = config().brewAttributionExpireTicks();
        long now = System.currentTimeMillis();
        brewers.entrySet().removeIf(entry -> (now - entry.getValue().time()) / 50L > expireTicks);
    }

    private String firstPotionType(ItemStack[] contents) {
        if (contents == null) {
            return "UNKNOWN";
        }
        for (ItemStack item : contents) {
            if (item == null || item.getType() == Material.AIR || !(item.getItemMeta() instanceof PotionMeta meta)) {
                continue;
            }
            return meta.getBasePotionType() == null ? "UNKNOWN" : meta.getBasePotionType().name();
        }
        return "UNKNOWN";
    }

    private String locationKey(Location location) {
        return (location.getWorld() == null ? "unknown" : location.getWorld().getUID())
                + ":" + location.getBlockX() + ":" + location.getBlockY() + ":" + location.getBlockZ();
    }

    private record DamageAttribution(UUID playerId, long time) {
    }

    private record BrewerUser(UUID uuid, long time) {
    }
}
