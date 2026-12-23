package emaki.jiuwu.craft.dungeon.listener;
import emaki.jiuwu.craft.corelib.api.condition.ConditionEvaluator;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.loot.LootTable;
import org.bukkit.loot.LootContext;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.action.ActionResult;
import emaki.jiuwu.craft.corelib.api.chat.ChatInputRequest;
import emaki.jiuwu.craft.corelib.api.chat.ChatInputResult;
import emaki.jiuwu.craft.corelib.api.item.ConfiguredItemDefinition;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.chat.ChatInputService;
import emaki.jiuwu.craft.corelib.api.debug.FailureRecorder;
import emaki.jiuwu.craft.corelib.api.economy.EconomyManager;
import emaki.jiuwu.craft.corelib.api.economy.EconomyProvider;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.dungeon.drop.RewardChestService;
import emaki.jiuwu.craft.dungeon.flow.ConditionEvaluator.EvalContext;
import emaki.jiuwu.craft.dungeon.flow.Facts;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.CheckpointShopDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.DamageModifierDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.LootChestDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.ShopItem;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.SpectatorZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowPoint;
import emaki.jiuwu.craft.dungeon.flow.FlowRuntime;
import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceRegistry;
import emaki.jiuwu.craft.dungeon.party.PartyView;
import emaki.jiuwu.craft.dungeon.state.PlayerStateService;
import emaki.jiuwu.craft.dungeon.team.TeamAccess;

public final class FlowModuleListener implements Listener {

    private static final long SWEEP_TICKS = 10L;
    private static final long SHOP_TIMEOUT_SECONDS = 60L;

    private final Plugin plugin;
    private final EmakiScheduling dispatcher;
    private final InstanceRegistry registry;
    private final PlayerStateService stateService;
    private final RewardChestService rewardChests;
    private final ChatInputService chatInput;
    private final MessageAccess messages;
    private final Set<UUID> visible = ConcurrentHashMap.newKeySet();

    private TaskToken sweepTask = TaskToken.UNAVAILABLE;

    public FlowModuleListener(Plugin plugin,
            EmakiScheduling dispatcher,
            InstanceRegistry registry,
            PlayerStateService stateService,
            RewardChestService rewardChests,
            ChatInputService chatInput,
            MessageAccess messages) {
        this.plugin = plugin;
        this.dispatcher = dispatcher;
        this.registry = registry;
        this.stateService = stateService;
        this.rewardChests = rewardChests;
        this.chatInput = chatInput;
        this.messages = messages;
    }

    public void start() {
        sweepTask = dispatcher.runGlobalTimer(plugin, this::sweepSpectators, SWEEP_TICKS, SWEEP_TICKS);
    }

    public void shutdown() {
        sweepTask.cancel();
        for (UUID playerId : visible) {
            stateService.setRoaming(playerId, false);
            Player player = Bukkit.getPlayer(playerId);
            if (player != null) {
                player.setInvulnerable(false);
            }
        }
        visible.clear();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        DungeonInstance instance = registry.get(victim.getWorld().getName());
        if (instance == null || instance.flowRuntime() == null) {
            return;
        }
        FlowRuntime runtime = instance.flowRuntime();
        if (runtime.definition().damageModifiers().isEmpty()) {
            return;
        }
        applyDamageModifiers(runtime, victim, event);
        if (event instanceof EntityDamageByEntityEvent byEntity) {
            Player attacker = attackerOf(byEntity);
            if (attacker != null && attacker.getWorld().equals(victim.getWorld())) {
                applyDamageModifiers(runtime, attacker, event);
            }
        }
    }

    private static Player attackerOf(EntityDamageByEntityEvent event) {
        Entity damager = event.getDamager();
        if (damager instanceof Player player) {
            return player;
        }
        if (damager instanceof Projectile projectile
                && projectile.getShooter() instanceof Player shooter) {
            return shooter;
        }
        return null;
    }

    private void applyDamageModifiers(FlowRuntime runtime, Player player, EntityDamageEvent event) {
        Location location = player.getLocation();
        EvalContext context = new EvalContext(player.getUniqueId(), runtime.factsView());
        for (DamageModifierDef def : runtime.definition().damageModifiers().values()) {
            if (!def.head().enabled() || def.region() == null) {
                continue;
            }
            if (!def.region().contains(location.getX(), location.getY(), location.getZ())) {
                continue;
            }
            if (!runtime.adjudicator().evaluator().evaluateAll(def.conditions(), "AND", context)) {
                continue;
            }
            double damage = event.getDamage() * def.multiplier();
            if (def.min() >= 0.0D) {
                damage = Math.max(def.min(), damage);
            }
            if (def.max() >= 0.0D) {
                damage = Math.min(def.max(), damage);
            }
            event.setDamage(Math.max(0.0D, damage));
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!(event.getInventory().getHolder(true) instanceof BlockState state)) {
            return;
        }
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }
        DungeonInstance instance = registry.get(state.getWorld().getName());
        if (instance == null || instance.flowRuntime() == null) {
            return;
        }
        FlowRuntime runtime = instance.flowRuntime();
        Block block = state.getBlock();
        for (Map.Entry<String, LootChestDef> entry : runtime.definition().lootChests().entrySet()) {
            LootChestDef def = entry.getValue();
            if (!def.head().enabled() || !matchesPoint(def.point(), block)) {
                continue;
            }
            handleLootChest(event, player, instance, runtime, entry.getKey(), def, block);
            return;
        }
    }

    private void handleLootChest(InventoryOpenEvent event, Player player, DungeonInstance instance,
            FlowRuntime runtime, String moduleId, LootChestDef def, Block block) {
        EvalContext context = new EvalContext(player.getUniqueId(), runtime.factsView());
        if (!runtime.adjudicator().evaluator().evaluateAll(def.conditions(), "AND", context)) {
            return;
        }
        List<ItemStack> loot = generate(def.lootTable(), block.getLocation());
        if (loot.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        synchronized (runtime) {
            Object refillRaw = runtime.fact(Facts.lootChestRefill(moduleId));
            long refillAt = refillRaw instanceof Number number ? number.longValue() : 0L;
            if (now < refillAt) {
                event.setCancelled(true);
                messages.send(player, "flow.loot_chest.claimed", Map.of());
                return;
            }
            runtime.setFact(Facts.lootChestOwner(moduleId), partyKeyOf(player.getUniqueId()));
            runtime.setFact(Facts.lootChestRefill(moduleId),
                    def.refillSeconds() <= 0 ? Long.MAX_VALUE : now + def.refillSeconds() * 1000L);
        }
        rewardChests.stage(instance.instanceId(), player.getUniqueId(), loot);
        messages.send(player, "flow.loot_chest.granted", Map.of("count", String.valueOf(loot.size())));
    }

    private static List<ItemStack> generate(String lootTable, Location location) {
        if (lootTable == null || lootTable.isBlank()) {
            return List.of();
        }
        if (location == null || location.getWorld() == null) {
            return List.of();
        }
        NamespacedKey key = NamespacedKey.fromString(lootTable);
        if (key == null) {
            return List.of();
        }
        LootTable table = Bukkit.getLootTable(key);
        if (table == null) {
            return List.of();
        }
        LootContext context = new LootContext.Builder(location).build();
        return new ArrayList<>(table.populateLoot(new Random(), context));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getClickedBlock() == null
                || event.getAction() != Action.RIGHT_CLICK_BLOCK
                || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        DungeonInstance instance = registry.get(player.getWorld().getName());
        if (instance == null || instance.flowRuntime() == null) {
            return;
        }
        FlowRuntime runtime = instance.flowRuntime();
        Block block = event.getClickedBlock();
        for (CheckpointShopDef shop : runtime.definition().checkpointShops().values()) {
            if (!shop.head().enabled() || !matchesPoint(shop.point(), block)) {
                continue;
            }
            event.setCancelled(true);
            openShop(player, instance, runtime, shop);
            return;
        }
    }

    private void openShop(Player player, DungeonInstance instance, FlowRuntime runtime, CheckpointShopDef shop) {
        EvalContext context = new EvalContext(player.getUniqueId(), runtime.factsView());
        if (!runtime.adjudicator().evaluator().evaluateAll(shop.conditions(), "AND", context)) {
            return;
        }
        if (shop.items().isEmpty()) {
            messages.send(player, "flow.shop.empty", Map.of());
            return;
        }
        StringBuilder prompt = new StringBuilder();
        for (int index = 0; index < shop.items().size(); index++) {
            ShopItem item = shop.items().get(index);
            prompt.append("<gray>").append(index + 1).append(". </gray><white>")
                    .append(item.item()).append(" x").append(item.amount())
                    .append("</white> <yellow>").append(item.price()).append("</yellow> ");
        }
        messages.send(player, "flow.shop.prompt", Map.of(
                "options", prompt.toString(),
                "currency", shop.currency()));
        chatInput.await(new ChatInputRequest(plugin, player, SHOP_TIMEOUT_SECONDS,
                List.of("取消", "cancel"), result -> {
                    if (result.status() == ChatInputResult.Status.TIMEOUT) {
                        messages.send(player, "flow.shop.expired", Map.of());
                        return;
                    }
                    if (!result.submitted()) {
                        messages.send(player, "flow.shop.aborted", Map.of());
                        return;
                    }
                    int index = parseIndex(Texts.lower(Texts.trim(result.text())), shop.items().size());
                    if (index < 0) {
                        messages.send(player, "flow.shop.invalid", Map.of());
                        return;
                    }
                    purchase(player, instance, runtime, shop, shop.items().get(index));
                }));
    }

    private void purchase(Player player, DungeonInstance instance, FlowRuntime runtime,
            CheckpointShopDef shop, ShopItem item) {
        EconomyProvider economy = economyOf(shop);
        if (!shop.provider().isBlank() && economy == null) {
            messages.send(player, "flow.shop.economy_unavailable", Map.of("provider", shop.provider()));
            return;
        }
        ItemStack stack = resolveItem(item.item(), item.amount());
        if (stack == null) {
            messages.send(player, "flow.shop.invalid", Map.of());
            return;
        }
        if (economy == null) {
            if (!chargeTokens(runtime, shop, item.price(), player)) {
                return;
            }
        } else {
            double balance = economy.getBalance(player, shop.currency());
            if (balance < item.price()) {
                messages.send(player, "flow.shop.insufficient", Map.of(
                        "price", String.valueOf(item.price()),
                        "balance", String.valueOf(balance)));
                return;
            }
            ActionResult charged = economy.remove(player, shop.currency(), item.price());
            if (!charged.success()) {
                messages.send(player, "flow.shop.failed", Map.of());
                return;
            }
        }
        for (ItemStack leftover : player.getInventory().addItem(stack).values()) {
            player.getWorld().dropItem(player.getLocation(), leftover);
        }
        messages.send(player, "flow.shop.bought", Map.of(
                "item", item.item(),
                "amount", String.valueOf(item.amount()),
                "price", String.valueOf(item.price()),
                "instance", instance.instanceId()));
    }

    private boolean chargeTokens(FlowRuntime runtime, CheckpointShopDef shop, int price, Player player) {
        synchronized (runtime) {
            double pool = balance(runtime, shop.currency());
            if (pool < price) {
                messages.send(player, "flow.shop.insufficient", Map.of(
                        "price", String.valueOf(price),
                        "balance", String.valueOf(pool)));
                return false;
            }
            runtime.setFact(shop.currency(), pool - price);
            return true;
        }
    }

    private static EconomyProvider economyOf(CheckpointShopDef shop) {
        if (shop.provider().isBlank()) {
            return null;
        }
        try {
            return EmakiCoreLibApi.requireService(EconomyManager.class)
                    .select(shop.provider(), shop.currency());
        } catch (RuntimeException | LinkageError exception) {
            FailureRecorder.recordIgnoredFailure("EmakiDungeon", "FlowModuleListener.java#3", exception);
            return null;
        }
    }

    private static int parseIndex(String text, int size) {
        try {
            int index = Integer.parseInt(text);
            return index >= 1 && index <= size ? index - 1 : -1;
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    private static double balance(FlowRuntime runtime, String currency) {
        Object raw = runtime.fact(currency);
        if (raw instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return raw == null ? 0.0D : Double.parseDouble(String.valueOf(raw));
        } catch (NumberFormatException exception) {
            return 0.0D;
        }
    }

    private static ItemStack resolveItem(String itemId, int amount) {
        try {
            Material material = Material.valueOf(itemId.toUpperCase(Locale.ROOT));
            if (material.isItem()) {
                return new ItemStack(material, amount);
            }
        } catch (IllegalArgumentException ignored) {
            FailureRecorder.recordIgnoredFailure("EmakiDungeon", "FlowModuleListener.java#1", ignored);
        }
        try {
            var result = EmakiCoreLibApi.createConfiguredItem(
                    new ConfiguredItemDefinition(itemId, amount, new HashMap<>()));
            if (result != null && result.success() && result.itemStack() != null) {
                return result.itemStack();
            }
        } catch (Throwable ignored) {
            FailureRecorder.recordIgnoredFailure("EmakiDungeon", "FlowModuleListener.java#2", ignored);
        }
        return null;
    }

    private static String partyKeyOf(UUID playerId) {
        PartyView party = TeamAccess.of(playerId);
        return party.isEmpty() || party.teamId() == null
                ? "self:" + playerId
                : "party:" + party.teamId();
    }

    private static boolean matchesPoint(FlowPoint point, Block block) {
        if (point == null) {
            return false;
        }
        return block.getX() == (int) Math.floor(point.x())
                && block.getY() == (int) Math.floor(point.y())
                && block.getZ() == (int) Math.floor(point.z());
    }

    private void sweepSpectators() {
        visible.removeIf(playerId -> {
            Player player = Bukkit.getPlayer(playerId);
            DungeonInstance owner = player == null ? null : registry.get(player.getWorld().getName());
            boolean live = owner != null && stateService.isSpectator(owner.instanceId(), playerId);
            if (live) {
                return false;
            }
            stateService.setRoaming(playerId, false);
            if (player != null) {
                dispatcher.runForEntity(plugin, player, () -> player.setInvulnerable(false));
            }
            return true;
        });
        for (DungeonInstance instance : registry.all()) {
            FlowRuntime runtime = instance.flowRuntime();
            World world = Bukkit.getWorld(instance.instanceId());
            if (runtime == null || world == null) {
                continue;
            }
            for (Player player : world.getPlayers()) {
                UUID playerId = player.getUniqueId();
                boolean marked = visible.contains(playerId);
                if (!stateService.isSpectator(instance.instanceId(), playerId)) {
                    if (marked) {
                        visible.remove(playerId);
                        stateService.setRoaming(playerId, false);
                        dispatcher.runForEntity(plugin, player, () -> player.setInvulnerable(false));
                    }
                    continue;
                }
                boolean inside = insideSpectatorZone(runtime, playerId, player.getLocation());
                if (inside == marked) {
                    continue;
                }
                if (inside) {
                    visible.add(playerId);
                    stateService.setRoaming(playerId, true);
                    dispatcher.runForEntity(plugin, player, () -> {
                        player.setGameMode(GameMode.ADVENTURE);
                        player.setInvulnerable(true);
                    });
                } else {
                    visible.remove(playerId);
                    stateService.setRoaming(playerId, false);
                    dispatcher.runForEntity(plugin, player, () -> {
                        player.setInvulnerable(false);
                        player.setGameMode(GameMode.SPECTATOR);
                    });
                }
            }
        }
    }

    private boolean insideSpectatorZone(FlowRuntime runtime, UUID playerId, Location location) {
        EvalContext context = new EvalContext(playerId, runtime.factsView());
        for (SpectatorZoneDef zone : runtime.definition().spectatorZones().values()) {
            if (!zone.head().enabled() || zone.region() == null
                    || !zone.region().contains(location.getX(), location.getY(), location.getZ())) {
                continue;
            }
            if (runtime.adjudicator().evaluator().evaluateAll(zone.conditions(), "AND", context)) {
                return true;
            }
        }
        return false;
    }


    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        if (!visible.remove(playerId)) {
            return;
        }
        stateService.setRoaming(playerId, false);
        Player player = event.getPlayer();
        dispatcher.runForEntity(plugin, player, () -> player.setInvulnerable(false));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVisibleAttack(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player player && visible.contains(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVisibleInteract(PlayerInteractEvent event) {
        if (visible.contains(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVisibleInteractEntity(PlayerInteractEntityEvent event) {
        if (visible.contains(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVisiblePickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && visible.contains(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVisibleDrop(PlayerDropItemEvent event) {
        if (visible.contains(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }
}
