package emaki.jiuwu.craft.storage.service;

import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.collection.UuidLongMap;
import emaki.jiuwu.craft.storage.EmakiStoragePlugin;
import emaki.jiuwu.craft.storage.model.StorageResult;
import emaki.jiuwu.craft.storage.config.AutoPickupConfig;
import emaki.jiuwu.craft.storage.log.StorageOperationSource;
import emaki.jiuwu.craft.storage.model.PlayerStorage;
import emaki.jiuwu.craft.corelib.api.debug.FailureRecorder;

public final class StorageAutoPickupService {

    public static final String PERMISSION = "emakistorage.autopickup";

    private static final long NOTIFY_NONE = Long.MIN_VALUE;

    private final EmakiStoragePlugin plugin;
    private final UuidLongMap notifyCooldowns = new UuidLongMap();
    private TaskToken scanTask;

    public StorageAutoPickupService(EmakiStoragePlugin plugin) {
        this.plugin = plugin;
    }

    public void configure() {
        stop();
        AutoPickupConfig config = config();
        if (!config.enabled() || !config.radiusMode()) {
            return;
        }
        int interval = config.scanIntervalTicks();
        scanTask = plugin.scheduling().runGlobalTimer(plugin, this::scanAll, interval, interval);
        if (scanTask.cancelled()) {
            scanTask = null;
        }
    }

    public void stop() {
        if (scanTask != null) {
            try {
                scanTask.cancel();
            } catch (RuntimeException swallowed) {
                FailureRecorder.recordIgnoredFailure("EmakiStorage", "StorageAutoPickupService.java#1", swallowed);
            }
            scanTask = null;
        }
        notifyCooldowns.clear();
    }

    public boolean isActiveFor(Player player) {
        return isActiveFor(player, config());
    }

    private boolean isActiveFor(Player player, AutoPickupConfig config) {
        if (!config.enabled() || player == null || !player.hasPermission(PERMISSION)) {
            return false;
        }
        PlayerStorage storage = plugin.dataStore().cached(player.getUniqueId());
        return storage != null && storage.autoPickupEnabled();
    }

    public void releasePlayer(UUID playerId) {
        if (playerId != null) {
            notifyCooldowns.remove(playerId);
        }
    }

    public boolean tryDepositAll(Player player, ItemStack stack) {
        if (player == null || stack == null || stack.getType().isAir() || stack.getAmount() <= 0) {
            return false;
        }
        if (!isActiveFor(player)) {
            return false;
        }

        PlayerStorage storage = plugin.dataStore().cached(player.getUniqueId());
        if (storage == null) {
            return false;
        }
        StorageResult result = plugin.transactionService().depositDirect(
                storage,
                player,
                plugin.capacityService().capacityOf(storage, player, plugin.appConfig().gui().storageRows() * 9),
                stack,
                stack.getAmount(),
                StorageOperationSource.AUTO_PICKUP
        );
        if (result.complete()) {
            return true;
        }
        notifyRejected(player, result);
        return false;
    }

    private void scanAll() {
        AutoPickupConfig config = config();
        if (!config.enabled() || !config.radiusMode()) {
            return;
        }
        double radius = config.radius();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (isActiveFor(player, config)) {
                collectNearby(player, radius);
            }
        }
    }

    private void collectNearby(Player player, double radius) {
        for (Entity entity : player.getNearbyEntities(radius, radius, radius)) {
            if (!(entity instanceof Item item)) {
                continue;
            }
            plugin.scheduling().runForEntity(plugin, item, () -> claimAndDeposit(player, item), () -> {
            });
        }
    }

    private void claimAndDeposit(Player player, Item item) {
        if (!item.isValid() || item.isDead() || item.getPickupDelay() > 0) {
            return;
        }

        UUID owner = item.getOwner();
        if (owner != null && !owner.equals(player.getUniqueId())) {
            return;
        }
        ItemStack stack = item.getItemStack().clone();
        if (stack.getType().isAir() || stack.getAmount() <= 0) {
            return;
        }
        Location dropLocation = item.getLocation().clone();
        item.remove();
        TaskToken scheduled = plugin.scheduling().runForEntity(plugin, player, () -> {
            if (!tryDepositAll(player, stack)) {
                restore(dropLocation, stack);
            }
        }, () -> restore(dropLocation, stack));
        if (scheduled.cancelled()) {
            restore(dropLocation, stack);
        }
    }

    private void restore(Location location, ItemStack stack) {
        if (location == null || location.getWorld() == null) {
            return;
        }
        plugin.scheduling().runAtLocation(plugin, location,
                () -> location.getWorld().dropItem(location, stack));
    }

    private void notifyRejected(Player player, StorageResult result) {
        AutoPickupConfig config = config();
        if (config.notifyCooldownMs() <= 0L || result.reasonKey() == null) {
            return;
        }
        long now = System.currentTimeMillis();
        long last = notifyCooldowns.getOrDefault(player.getUniqueId(), NOTIFY_NONE);
        if (last != NOTIFY_NONE && now - last < config.notifyCooldownMs()) {
            return;
        }
        notifyCooldowns.put(player.getUniqueId(), now);
        plugin.messageService().send(player, "auto_pickup.rejected");
    }

    private AutoPickupConfig config() {
        AutoPickupConfig config = plugin.appConfig() == null ? null : plugin.appConfig().autoPickup();
        return config == null ? AutoPickupConfig.defaults() : config;
    }
}
