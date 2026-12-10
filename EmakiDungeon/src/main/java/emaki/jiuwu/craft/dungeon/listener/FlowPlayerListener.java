package emaki.jiuwu.craft.dungeon.listener;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.PotionSplashEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.dungeon.flow.EventIngressKeys;
import emaki.jiuwu.craft.dungeon.flow.MobIdentity;
import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;
import emaki.jiuwu.craft.dungeon.instance.EventIngress.IngressEvent;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceRegistry;
import io.papermc.paper.event.player.AsyncChatEvent;

public final class FlowPlayerListener implements Listener {

    private static final long HEAL_WINDOW_MS = 250L;
    private static final int HEAL_PRUNE_THRESHOLD = 256;

    private record HealerWindow(UUID healerId, long at) {
    }

    private final InstanceRegistry registry;
    private final Map<UUID, HealerWindow> healers = new ConcurrentHashMap<>();

    public FlowPlayerListener(InstanceRegistry registry) {
        this.registry = registry;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        DungeonInstance instance = registry.get(victim.getWorld().getName());
        if (instance == null) {
            return;
        }
        Map<String, Object> payload = new HashMap<>();
        payload.put(EventIngressKeys.KEY_PLAYER, victim.getUniqueId());
        payload.put(EventIngressKeys.KEY_ATTACKER, attackerOf(event));
        payload.put(EventIngressKeys.KEY_DAMAGE, format(event.getFinalDamage()));
        payload.put(EventIngressKeys.KEY_CAUSE, causeOf(event));
        payload.put(EventIngressKeys.KEY_CRITICAL, String.valueOf(critical(event)));
        payload.put(EventIngressKeys.KEY_BLOCKED, String.valueOf(blocked(event)));
        payload.put(EventIngressKeys.KEY_HEALTH_PERCENT,
                healthPercent(victim.getHealth(), maxHealth(victim)));
        instance.ingress().post(new IngressEvent(EventIngressKeys.PLAYER_DAMAGE,
                victim.getUniqueId().toString(), payload));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRegain(EntityRegainHealthEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        DungeonInstance instance = registry.get(player.getWorld().getName());
        if (instance == null) {
            return;
        }
        double max = maxHealth(player);
        double after = Math.min(max, player.getHealth() + event.getAmount());
        Map<String, Object> payload = new HashMap<>();
        payload.put(EventIngressKeys.KEY_PLAYER, player.getUniqueId());
        payload.put(EventIngressKeys.KEY_HEALER, healerOf(player.getUniqueId()));
        payload.put(EventIngressKeys.KEY_AMOUNT, format(event.getAmount()));
        payload.put(EventIngressKeys.KEY_CAUSE, event.getRegainReason().name());
        payload.put(EventIngressKeys.KEY_HEALTH_PERCENT, healthPercent(after, max));
        instance.ingress().post(new IngressEvent(EventIngressKeys.PLAYER_HEAL,
                player.getUniqueId().toString(), payload));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSplash(PotionSplashEvent event) {
        if (!(event.getEntity().getShooter() instanceof Player thrower)) {
            return;
        }
        boolean healing = event.getEntity().getEffects().stream()
                .anyMatch(effect -> effect.getType().equals(PotionEffectType.INSTANT_HEALTH));
        if (!healing) {
            return;
        }
        long now = System.currentTimeMillis();
        for (LivingEntity affected : event.getAffectedEntities()) {
            if (affected instanceof Player) {
                healers.put(affected.getUniqueId(), new HealerWindow(thrower.getUniqueId(), now));
            }
        }
        if (healers.size() > HEAL_PRUNE_THRESHOLD) {
            healers.entrySet().removeIf(entry -> now - entry.getValue().at() > HEAL_WINDOW_MS);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPotionEffect(EntityPotionEffectEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        DungeonInstance instance = registry.get(player.getWorld().getName());
        if (instance == null) {
            return;
        }
        PotionEffect effect = event.getNewEffect() != null ? event.getNewEffect() : event.getOldEffect();
        Map<String, Object> payload = new HashMap<>();
        payload.put(EventIngressKeys.KEY_PLAYER, player.getUniqueId());
        payload.put(EventIngressKeys.KEY_EFFECT_TYPE,
                effect == null ? "" : effect.getType().getKey().toString());
        payload.put(EventIngressKeys.KEY_AMPLIFIER,
                effect == null ? "0" : String.valueOf(effect.getAmplifier()));
        payload.put(EventIngressKeys.KEY_DURATION,
                effect == null ? "0" : String.valueOf(effect.getDuration()));
        instance.ingress().post(new IngressEvent(EventIngressKeys.POTION_EFFECT,
                player.getUniqueId().toString(), payload));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        DungeonInstance instance = registry.get(player.getWorld().getName());
        if (instance == null) {
            return;
        }
        Entity target = event.getRightClicked();
        String mobId = target instanceof LivingEntity living ? MobIdentity.mobIdOf(living) : "";
        Map<String, Object> payload = new HashMap<>();
        payload.put(EventIngressKeys.KEY_PLAYER, player.getUniqueId());
        payload.put(EventIngressKeys.KEY_ENTITY, target.getUniqueId().toString());
        payload.put(EventIngressKeys.KEY_ENTITY_TYPE, MobIdentity.entityType(target));
        payload.put(EventIngressKeys.KEY_MOB_ID, mobId);
        instance.ingress().post(new IngressEvent(EventIngressKeys.INTERACT_ENTITY,
                target.getUniqueId().toString(), payload));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        DungeonInstance instance = registry.get(player.getWorld().getName());
        if (instance == null) {
            return;
        }
        ItemStack stack = event.getItem().getItemStack();
        Map<String, Object> payload = new HashMap<>();
        payload.put(EventIngressKeys.KEY_PLAYER, player.getUniqueId());
        payload.put(EventIngressKeys.KEY_ITEM_ID, MobIdentity.dropId(stack));
        payload.put(EventIngressKeys.KEY_AMOUNT, String.valueOf(stack.getAmount()));
        instance.ingress().post(new IngressEvent(EventIngressKeys.ITEM_PICKUP,
                player.getUniqueId().toString(), payload));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        DungeonInstance instance = registry.get(player.getWorld().getName());
        if (instance == null) {
            return;
        }
        ItemStack stack = event.getItemDrop().getItemStack();
        Map<String, Object> payload = new HashMap<>();
        payload.put(EventIngressKeys.KEY_PLAYER, player.getUniqueId());
        payload.put(EventIngressKeys.KEY_ITEM_ID, MobIdentity.dropId(stack));
        payload.put(EventIngressKeys.KEY_AMOUNT, String.valueOf(stack.getAmount()));
        instance.ingress().post(new IngressEvent(EventIngressKeys.ITEM_DROP,
                player.getUniqueId().toString(), payload));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        DungeonInstance instance = registry.get(player.getWorld().getName());
        if (instance == null) {
            return;
        }
        Map<String, Object> payload = new HashMap<>();
        payload.put(EventIngressKeys.KEY_PLAYER, player.getUniqueId());
        payload.put(EventIngressKeys.KEY_CHANNEL, "dungeon");
        payload.put(EventIngressKeys.KEY_MESSAGE, MiniMessages.plainText(event.message()));
        instance.ingress().post(new IngressEvent(EventIngressKeys.PLAYER_CHAT,
                player.getUniqueId().toString(), payload));
    }

    private String healerOf(UUID playerId) {
        HealerWindow window = healers.get(playerId);
        if (window == null) {
            return "";
        }
        if (System.currentTimeMillis() - window.at() > HEAL_WINDOW_MS) {
            healers.remove(playerId);
            return "";
        }
        return window.healerId().toString();
    }

    private static String attackerOf(EntityDamageEvent event) {
        DamageSource source = event.getDamageSource();
        Entity causing = source == null ? null : source.getCausingEntity();
        if (causing == null && event instanceof EntityDamageByEntityEvent byEntity) {
            causing = byEntity.getDamager();
        }
        return causing == null ? "" : causing.getUniqueId().toString();
    }

    private static String causeOf(EntityDamageEvent event) {
        DamageSource source = event.getDamageSource();
        if (source == null || source.getDamageType() == null) {
            return "";
        }
        return source.getDamageType().getKey().getKey().toUpperCase(Locale.ROOT);
    }

    private static boolean critical(EntityDamageEvent event) {
        return event instanceof EntityDamageByEntityEvent byEntity && byEntity.isCritical();
    }

    private static boolean blocked(EntityDamageEvent event) {
        return event.getEntity() instanceof HumanEntity human && human.isBlocking();
    }

    private static double maxHealth(Player player) {
        AttributeInstance attribute = player.getAttribute(Attribute.MAX_HEALTH);
        return attribute == null ? 20.0D : attribute.getValue();
    }

    private static double healthPercent(double health, double max) {
        return max <= 0.0D ? 100.0D : health / max * 100.0D;
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
