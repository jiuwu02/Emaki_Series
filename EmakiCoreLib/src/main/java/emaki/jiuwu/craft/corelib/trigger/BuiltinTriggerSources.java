package emaki.jiuwu.craft.corelib.trigger;
import emaki.jiuwu.craft.corelib.api.trigger.LookTargetResolver;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.bukkit.Location;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Trident;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.projectiles.ProjectileSource;

import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.trigger.CoreDeathContextProvider;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerHandler;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerKind;

public final class BuiltinTriggerSources {

    private static final int LOOK_TARGET_DISTANCE = 32;
    private static final long DEFAULT_COMBO_TIMEOUT_TICKS = 60L;
    private static final long DEFAULT_TIMER_INTERVAL_TICKS = 20L;

    private final Plugin plugin;
    private volatile BuiltinTriggerCenter center;
    private final EmakiScheduling scheduling;
    private final Supplier<Long> comboTimeoutTicks;
    private final Supplier<Long> timerIntervalTicks;
    private final Map<UUID, ComboState> comboStates = new ConcurrentHashMap<>();
    private final Map<UUID, Player> timerPlayers = new ConcurrentHashMap<>();

    private volatile TaskToken timerTask;
    private volatile TaskToken timerInitTask;
    private volatile Listener timerPlayerListener;
    private volatile boolean timerRequested;
    private volatile boolean timerRunning;

    public BuiltinTriggerSources(Plugin plugin,
            BuiltinTriggerCenter center,
            EmakiScheduling scheduling,
            Supplier<Long> comboTimeoutTicks,
            Supplier<Long> timerIntervalTicks) {
        this.plugin = plugin;
        this.center = center;
        this.scheduling = scheduling;
        this.comboTimeoutTicks = comboTimeoutTicks;
        this.timerIntervalTicks = timerIntervalTicks;
    }

    public void bindCenter(BuiltinTriggerCenter center) {
        this.center = center;
    }

    public Listener create(CoreTriggerKind kind) {
        return switch (kind) {
            case LEFT_CLICK, RIGHT_CLICK, SHIFT_LEFT_CLICK, SHIFT_RIGHT_CLICK,
                    LEFT_CLICK_AIR, RIGHT_CLICK_AIR, RIGHT_CLICK_BLOCK -> new InteractListener(kind);
            case DROP_Q -> new DropQListener();
            case HOTBAR -> new HotbarListener();
            case ATTACK, DAMAGED_BY_ENTITY, COMBO_ATTACK, LEFT_CLICK_ENTITY, DAMAGE_DEALT
                    -> new DamageByEntityListener(kind);
            case DAMAGED -> new DamageListener();
            case DEATH -> new PlayerDeathListener();
            case KILL_ENTITY, KILL_PLAYER -> new EntityDeathListener(kind);
            case SHOOT_BOW -> new ShootBowListener();
            case SHOOT_TRIDENT -> new TridentLaunchListener();
            case ARROW_HIT, ARROW_LAND, TRIDENT_HIT, TRIDENT_LAND -> new ProjectileHitListener(kind);
            case BREAK_BLOCK -> new BlockBreakListener();
            case PLACE_BLOCK -> new BlockPlaceListener();
            case DROP_ITEM, SHIFT_DROP_ITEM -> new DropItemListener(kind);
            case SWAP_ITEMS, SHIFT_SWAP_ITEMS -> new SwapHandsListener(kind);
            case LOGIN -> new JoinListener();
            case SNEAK -> new SneakListener();
            case TELEPORT -> new TeleportListener();
            case CONSUME -> new ConsumeListener();
            case TIMER -> null;
        };
    }

    public synchronized void stopTimer() {
        timerRequested = false;
        TaskToken pending = timerInitTask;
        timerInitTask = null;
        if (pending != null) {
            pending.cancel();
        }
        if (!scheduling.ownsGlobal()) {
            if (timerRunning) {
                scheduling.runGlobal(plugin, this::stopTimerOnGlobal);
            }
            return;
        }
        stopTimerOnGlobal();
    }

    private synchronized void stopTimerOnGlobal() {
        if (timerRequested) {
            return;
        }
        if (!timerRunning) {
            return;
        }
        timerRunning = false;
        TaskToken current = timerTask;
        timerTask = null;
        Listener listener = timerPlayerListener;
        timerPlayerListener = null;
        timerPlayers.clear();
        if (current != null) {
            current.cancel();
        }
        if (listener != null) {
            HandlerList.unregisterAll(listener);
        }
    }

    public boolean isTimerRunning() {
        return timerRunning;
    }

    public long effectiveTimerIntervalTicks() {
        Long configured = timerIntervalTicks.get();
        return configured == null || configured <= 0L
                ? DEFAULT_TIMER_INTERVAL_TICKS
                : configured;
    }

    public synchronized void restartTimerIfRunning() {
        if (!timerRunning || !timerRequested) {
            return;
        }
        if (!scheduling.ownsGlobal()) {
            scheduling.runGlobal(plugin, this::restartTimerIfRunning);
            return;
        }
        timerRequested = false;
        stopTimerOnGlobal();
        startTimer();
    }

    public void stop() {
        stopTimer();
        comboStates.clear();
    }

    private boolean fire(CoreTriggerKind kind, Player player, Event event, Map<String, String> variables) {
        return fire(kind, player, event, null, variables);
    }

    private boolean fire(CoreTriggerKind kind, Player player, Event event, Entity target,
            Map<String, String> variables) {
        Map<String, String> merged = new LinkedHashMap<>();
        merged.put("trigger", kind.id());
        merged.put("trigger_id", kind.namespacedId());
        merged.put("sneaking", String.valueOf(player.isSneaking()));
        merged.put("occurred_at", String.valueOf(System.currentTimeMillis()));
        merged.putAll(variables);
        if (target != null) {
            merged.put(CoreTriggerHandler.CoreTriggerContext.TARGET_UUID, target.getUniqueId().toString());
            merged.put(CoreTriggerHandler.CoreTriggerContext.TARGET_TYPE, target.getType().name());
        }
        CoreTriggerHandler.CoreTriggerContext context = new CoreTriggerHandler.CoreTriggerContext(
                kind.id(), player.getUniqueId(),
                target == null ? null : target.getUniqueId(), merged);
        return center.fire(kind, context);
    }

    private static void cancel(Event event, boolean shouldCancel) {
        if (shouldCancel && event instanceof Cancellable cancellable) {
            cancellable.setCancelled(true);
        }
    }

    private static Map<String, String> variables() {
        return new LinkedHashMap<>();
    }

    private static void putLocation(Map<String, String> target, Location location) {
        target.put("x", String.valueOf(location.getX()));
        target.put("y", String.valueOf(location.getY()));
        target.put("z", String.valueOf(location.getZ()));
        target.put("world", location.getWorld() == null ? "" : location.getWorld().getName());
    }

    private static void putItem(Map<String, String> target, ItemStack stack) {
        if (stack == null) {
            return;
        }
        target.put("item_id", stack.getType().name());
        target.put("item_amount", String.valueOf(stack.getAmount()));
    }

    private static String damageCause(EntityDamageEvent event) {
        return event.getDamageSource() == null || event.getDamageSource().getDamageType() == null
                ? ""
                : event.getDamageSource().getDamageType().getKey().getKey().toUpperCase(Locale.ROOT);
    }

    private static Player playerFromDamager(Entity damager) {
        if (damager instanceof Player player) {
            return player;
        }
        if (damager instanceof Projectile projectile) {
            return playerFromProjectile(projectile);
        }
        return null;
    }

    private static Player playerFromProjectile(Projectile projectile) {
        ProjectileSource shooter = projectile.getShooter();
        return shooter instanceof Player player ? player : null;
    }

    private record ComboState(int count, long lastHitTick) {
    }

    private final class InteractListener implements Listener {

        private final CoreTriggerKind kind;

        private InteractListener(CoreTriggerKind kind) {
            this.kind = kind;
        }

        @EventHandler(priority = EventPriority.NORMAL)
        public void onInteract(PlayerInteractEvent event) {
            if (event.useItemInHand() == Event.Result.DENY) {
                return;
            }
            Player player = event.getPlayer();
            boolean sneaking = player.isSneaking();
            CoreTriggerKind base = switch (event.getAction()) {
                case LEFT_CLICK_AIR, LEFT_CLICK_BLOCK ->
                        sneaking ? CoreTriggerKind.SHIFT_LEFT_CLICK : CoreTriggerKind.LEFT_CLICK;
                case RIGHT_CLICK_AIR, RIGHT_CLICK_BLOCK ->
                        sneaking ? CoreTriggerKind.SHIFT_RIGHT_CLICK : CoreTriggerKind.RIGHT_CLICK;
                default -> null;
            };
            if (base == null) {
                return;
            }
            CoreTriggerKind surface = switch (event.getAction()) {
                case LEFT_CLICK_AIR -> CoreTriggerKind.LEFT_CLICK_AIR;
                case RIGHT_CLICK_AIR -> CoreTriggerKind.RIGHT_CLICK_AIR;
                case RIGHT_CLICK_BLOCK -> CoreTriggerKind.RIGHT_CLICK_BLOCK;
                default -> null;
            };
            if (base != kind && surface != kind) {
                return;
            }
            Entity target = LookTargetResolver.resolve(player, LOOK_TARGET_DISTANCE);
            Map<String, String> values = variables();
            putLocation(values, target == null ? player.getLocation() : target.getLocation());
            cancel(event, fire(kind, player, event, target, values));
        }
    }

    private final class DropQListener implements Listener {

        @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
        public void onDrop(PlayerDropItemEvent event) {
            Map<String, String> values = variables();
            putItem(values, event.getItemDrop().getItemStack());
            cancel(event, fire(CoreTriggerKind.DROP_Q, event.getPlayer(), event, values));
        }
    }

    private final class HotbarListener implements Listener {

        @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
        public void onHotbar(PlayerItemHeldEvent event) {
            Map<String, String> values = variables();
            values.put("slot", String.valueOf(event.getNewSlot() + 1));
            cancel(event, fire(CoreTriggerKind.HOTBAR, event.getPlayer(), event, values));
        }
    }

    private final class DamageByEntityListener implements Listener {

        private final CoreTriggerKind kind;

        private DamageByEntityListener(CoreTriggerKind kind) {
            this.kind = kind;
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onDamageByEntity(EntityDamageByEntityEvent event) {
            if (kind == CoreTriggerKind.DAMAGED_BY_ENTITY) {
                if (!(event.getEntity() instanceof Player damaged)) {
                    return;
                }
                Map<String, String> values = variables();
                values.put("damage", String.valueOf(event.getFinalDamage()));
                values.put("cause", damageCause(event));
                fire(kind, damaged, event, event.getDamager(), values);
                return;
            }
            Player attacker = playerFromDamager(event.getDamager());
            if (attacker == null) {
                return;
            }
            if (kind == CoreTriggerKind.ATTACK) {
                Map<String, String> values = variables();
                values.put("damage", String.valueOf(event.getFinalDamage()));
                values.put("cause", damageCause(event));
                fire(kind, attacker, event, event.getEntity(), values);
                return;
            }
            if (kind == CoreTriggerKind.LEFT_CLICK_ENTITY) {
                Map<String, String> values = variables();
                values.put("damage", String.valueOf(event.getDamage()));
                fire(kind, attacker, event, event.getEntity(), values);
                return;
            }
            if (kind == CoreTriggerKind.DAMAGE_DEALT) {
                if (event.getFinalDamage() <= 0D || !event.getEntity().isValid()
                        || attacker.equals(event.getEntity())) {
                    return;
                }
                Map<String, String> values = variables();
                values.put("damage", String.valueOf(event.getFinalDamage()));
                fire(kind, attacker, event, event.getEntity(), values);
                return;
            }
            dispatchCombo(attacker, event, event.getEntity());
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onQuit(PlayerQuitEvent event) {
            comboStates.remove(event.getPlayer().getUniqueId());
        }

        private void dispatchCombo(Player attacker, Event event, Entity target) {
            UUID playerId = attacker.getUniqueId();
            long currentTick = attacker.getWorld().getFullTime();
            long timeout = comboTimeoutTicks.get() == null ? DEFAULT_COMBO_TIMEOUT_TICKS : comboTimeoutTicks.get();
            ComboState state = comboStates.get(playerId);
            int count = state == null || (currentTick - state.lastHitTick()) > timeout ? 1 : state.count() + 1;
            comboStates.put(playerId, new ComboState(count, currentTick));
            Map<String, String> values = variables();
            values.put("combo_count", String.valueOf(count));
            fire(CoreTriggerKind.COMBO_ATTACK, attacker, event, target, values);
        }
    }

    private final class DamageListener implements Listener {

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onDamage(EntityDamageEvent event) {
            if (!(event.getEntity() instanceof Player player)) {
                return;
            }
            Map<String, String> values = variables();
            values.put("damage", String.valueOf(event.getFinalDamage()));
            values.put("cause", damageCause(event));
            fire(CoreTriggerKind.DAMAGED, player, event, values);
        }
    }

    private final class PlayerDeathListener implements Listener {

        @EventHandler(priority = EventPriority.MONITOR)
        public void onPlayerDeath(PlayerDeathEvent event) {
            Player player = event.getEntity();
            Map<String, String> values = variables();
            values.put("cause", event.getDamageSource() == null || event.getDamageSource().getDamageType() == null
                    ? ""
                    : event.getDamageSource().getDamageType().getKey().getKey().toUpperCase(Locale.ROOT));
            LivingEntity killer = player.getKiller();
            if (killer != null) {
                values.put("killer_uuid", killer.getUniqueId().toString());
                values.put("killer_type", killer.getType().name());
            }
            Location location = player.getLocation();
            putLocation(values, location);
            values.put("world", location.getWorld() == null ? "" : location.getWorld().getName());
            values.put(CoreDeathContextProvider.IN_DUNGEON, "false");
            values.put(CoreDeathContextProvider.DUNGEON_ID, "");
            values.put(CoreDeathContextProvider.INSTANCE_ID, "");
            values.put(CoreDeathContextProvider.REMAINING_LIVES, "");
            values.putAll(center.deathVariables(player.getUniqueId()));
            fire(CoreTriggerKind.DEATH, player, event, values);
        }
    }

    private final class EntityDeathListener implements Listener {

        private final CoreTriggerKind kind;

        private EntityDeathListener(CoreTriggerKind kind) {
            this.kind = kind;
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onEntityDeath(EntityDeathEvent event) {
            Player killer = event.getEntity().getKiller();
            if (killer == null) {
                return;
            }
            boolean victimIsPlayer = event.getEntity() instanceof Player;
            if (kind == CoreTriggerKind.KILL_PLAYER && !victimIsPlayer) {
                return;
            }
            if (kind == CoreTriggerKind.KILL_ENTITY && victimIsPlayer) {
                return;
            }
            Map<String, String> values = variables();
            fire(kind, killer, event, event.getEntity(), values);
        }
    }

    private final class ShootBowListener implements Listener {

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onShootBow(EntityShootBowEvent event) {
            if (!(event.getEntity() instanceof Player player)) {
                return;
            }
            fire(CoreTriggerKind.SHOOT_BOW, player, event, variables());
        }
    }

    private final class TridentLaunchListener implements Listener {

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onLaunch(ProjectileLaunchEvent event) {
            if (!(event.getEntity() instanceof Trident trident)) {
                return;
            }
            Player player = playerFromProjectile(trident);
            if (player != null) {
                fire(CoreTriggerKind.SHOOT_TRIDENT, player, event, variables());
            }
        }
    }

    private final class ProjectileHitListener implements Listener {

        private final CoreTriggerKind kind;

        private ProjectileHitListener(CoreTriggerKind kind) {
            this.kind = kind;
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onHit(ProjectileHitEvent event) {
            Projectile projectile = event.getEntity();
            Player shooter = playerFromProjectile(projectile);
            if (shooter == null) {
                return;
            }
            boolean trident = projectile instanceof Trident;
            boolean arrow = projectile instanceof AbstractArrow && !trident;
            if (!trident && !arrow) {
                return;
            }
            Entity hitEntity = event.getHitEntity();
            boolean landed = hitEntity == null;
            boolean matches = switch (kind) {
                case TRIDENT_HIT -> trident && !landed;
                case TRIDENT_LAND -> trident && landed;
                case ARROW_HIT -> arrow && !landed;
                case ARROW_LAND -> arrow && landed;
                default -> false;
            };
            if (!matches) {
                return;
            }
            Location hitLocation = hitEntity != null
                    ? hitEntity.getLocation()
                    : event.getHitBlock() != null
                            ? event.getHitBlock().getLocation().add(0.5D, 0.5D, 0.5D)
                            : projectile.getLocation();
            Map<String, String> values = variables();
            putLocation(values, hitLocation);
            fire(kind, shooter, event, hitEntity, values);
        }
    }

    private final class BlockBreakListener implements Listener {

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onBreak(BlockBreakEvent event) {
            Map<String, String> values = variables();
            values.put("block_type", event.getBlock().getType().name());
            putLocation(values, event.getBlock().getLocation().add(0.5D, 0.5D, 0.5D));
            fire(CoreTriggerKind.BREAK_BLOCK, event.getPlayer(), event, values);
        }
    }

    private final class BlockPlaceListener implements Listener {

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onPlace(BlockPlaceEvent event) {
            Map<String, String> values = variables();
            values.put("block_type", event.getBlockPlaced().getType().name());
            putLocation(values, event.getBlockPlaced().getLocation().add(0.5D, 0.5D, 0.5D));
            fire(CoreTriggerKind.PLACE_BLOCK, event.getPlayer(), event, values);
        }
    }

    private final class DropItemListener implements Listener {

        private final CoreTriggerKind kind;

        private DropItemListener(CoreTriggerKind kind) {
            this.kind = kind;
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onDrop(PlayerDropItemEvent event) {
            boolean sneaking = event.getPlayer().isSneaking();
            CoreTriggerKind resolved = sneaking ? CoreTriggerKind.SHIFT_DROP_ITEM : CoreTriggerKind.DROP_ITEM;
            if (resolved != kind) {
                return;
            }
            Map<String, String> values = variables();
            putItem(values, event.getItemDrop().getItemStack());
            fire(kind, event.getPlayer(), event, values);
        }
    }

    private final class SwapHandsListener implements Listener {

        private final CoreTriggerKind kind;

        private SwapHandsListener(CoreTriggerKind kind) {
            this.kind = kind;
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onSwap(PlayerSwapHandItemsEvent event) {
            boolean sneaking = event.getPlayer().isSneaking();
            CoreTriggerKind resolved = sneaking ? CoreTriggerKind.SHIFT_SWAP_ITEMS : CoreTriggerKind.SWAP_ITEMS;
            if (resolved != kind) {
                return;
            }
            Map<String, String> values = variables();
            ItemStack mainHand = event.getMainHandItem();
            ItemStack offHand = event.getOffHandItem();
            values.put("main_hand_id", mainHand == null ? "" : mainHand.getType().name());
            values.put("off_hand_id", offHand == null ? "" : offHand.getType().name());
            fire(kind, event.getPlayer(), event, values);
        }
    }

    private final class JoinListener implements Listener {

        @EventHandler(priority = EventPriority.MONITOR)
        public void onJoin(PlayerJoinEvent event) {
            fire(CoreTriggerKind.LOGIN, event.getPlayer(), event, variables());
        }
    }

    private final class SneakListener implements Listener {

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onSneak(PlayerToggleSneakEvent event) {
            if (event.isSneaking()) {
                fire(CoreTriggerKind.SNEAK, event.getPlayer(), event, variables());
            }
        }
    }

    private final class TeleportListener implements Listener {

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onTeleport(PlayerTeleportEvent event) {
            Location from = event.getFrom();
            Location to = event.getTo();
            if (to == null) {
                return;
            }
            Map<String, String> values = variables();
            values.put("from_x", String.valueOf(from.getX()));
            values.put("from_y", String.valueOf(from.getY()));
            values.put("from_z", String.valueOf(from.getZ()));
            values.put("to_x", String.valueOf(to.getX()));
            values.put("to_y", String.valueOf(to.getY()));
            values.put("to_z", String.valueOf(to.getZ()));
            fire(CoreTriggerKind.TELEPORT, event.getPlayer(), event, values);
        }
    }

    private final class ConsumeListener implements Listener {

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onConsume(PlayerItemConsumeEvent event) {
            Map<String, String> values = variables();
            putItem(values, event.getItem());
            fire(CoreTriggerKind.CONSUME, event.getPlayer(), event, values);
        }
    }

    public synchronized void startTimer() {
        timerRequested = true;
        if (!scheduling.ownsGlobal()) {
            if (timerRunning || timerInitTask != null) {
                return;
            }
            timerInitTask = scheduling.runGlobal(plugin, this::startTimerOnGlobal);
            return;
        }
        startTimerOnGlobal();
    }

    private synchronized void startTimerOnGlobal() {
        timerInitTask = null;
        if (!timerRequested) {
            return;
        }
        if (timerRunning) {
            return;
        }
        timerRunning = true;
        timerPlayers.clear();
        TimerPlayerListener listener = new TimerPlayerListener();
        timerPlayerListener = listener;
        plugin.getServer().getPluginManager().registerEvents(listener, plugin);
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            timerPlayers.put(player.getUniqueId(), player);
        }
        TaskToken existing = timerTask;
        if (existing != null) {
            existing.cancel();
        }
        long interval = effectiveTimerIntervalTicks();
        timerTask = scheduling.runGlobalTimer(plugin, () -> {
            if (!center.hasSubscribers(CoreTriggerKind.TIMER.id())) {
                return;
            }
            for (Player player : timerPlayers.values()) {
                scheduling.runForEntity(plugin, player, () -> {
                    if (!player.isOnline()) {
                        return;
                    }
                    Map<String, String> values = variables();
                    values.put("timer_index", String.valueOf(player.getWorld().getFullTime()));
                    fire(CoreTriggerKind.TIMER, player, null, values);
                }, null);
            }
        }, interval, interval);
    }

    private final class TimerPlayerListener implements Listener {

        @EventHandler(priority = EventPriority.MONITOR)
        public void onJoin(PlayerJoinEvent event) {
            if (timerRunning) {
                timerPlayers.put(event.getPlayer().getUniqueId(), event.getPlayer());
            }
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onQuit(PlayerQuitEvent event) {
            timerPlayers.remove(event.getPlayer().getUniqueId());
        }
    }
}
