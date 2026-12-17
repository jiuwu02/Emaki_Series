package emaki.jiuwu.craft.dungeon.listener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;

import com.magmaguy.elitemobs.api.EliteMobRemoveEvent;

import emaki.jiuwu.craft.dungeon.flow.EventIngressKeys;
import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.dungeon.flow.MobDeathDeduplicator;
import emaki.jiuwu.craft.dungeon.flow.MobIdentity;
import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;
import emaki.jiuwu.craft.dungeon.instance.EventIngress.IngressEvent;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceRegistry;
import io.lumine.mythic.bukkit.events.MythicMobDespawnEvent;
import net.citizensnpcs.api.event.NPCDespawnEvent;

public final class FlowMobListener implements Listener {

    private final InstanceRegistry registry;
    private final MobDeathDeduplicator despawns = new MobDeathDeduplicator();

    public FlowMobListener(InstanceRegistry registry) {
        this.registry = registry;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof LivingEntity victim) || victim instanceof Player) {
            return;
        }
        DungeonInstance instance = registry.get(victim.getWorld().getName());
        if (instance == null) {
            return;
        }
        String mobId = MobIdentity.mobIdOf(victim);
        double remaining = Math.max(0.0D, victim.getHealth() - event.getFinalDamage());
        Map<String, Object> payload = new HashMap<>();
        payload.put(EventIngressKeys.KEY_ENTITY, victim.getUniqueId());
        payload.put(EventIngressKeys.KEY_ATTACKER, attackerOf(event));
        payload.put(EventIngressKeys.KEY_MOB_ID, mobId);
        payload.put(EventIngressKeys.KEY_DAMAGE, format(event.getFinalDamage()));
        payload.put(EventIngressKeys.KEY_REMAINING_HEALTH, format(remaining));
        instance.ingress().post(new IngressEvent(EventIngressKeys.MOB_DAMAGE, mobId, payload));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onUnload(EntitiesUnloadEvent event) {
        DungeonInstance instance = registry.get(event.getChunk().getWorld().getName());
        if (instance == null) {
            return;
        }
        for (Entity entity : event.getEntities()) {
            if (!(entity instanceof LivingEntity living) || living instanceof Player) {
                continue;
            }
            String mobId = MobIdentity.mobIdOf(living);
            post(instance, living, mobId, MobIdentity.sourceOf(mobId), "unload");
        }
    }

    void post(DungeonInstance instance, LivingEntity entity, String mobId, String source, String reason) {
        if (!despawns.accept(entity.getUniqueId())) {
            return;
        }
        Map<String, Object> payload = new HashMap<>();
        payload.put(EventIngressKeys.KEY_ENTITY, entity.getUniqueId());
        payload.put(EventIngressKeys.KEY_MOB_ID, mobId);
        payload.put(EventIngressKeys.KEY_SOURCE, source);
        payload.put(EventIngressKeys.KEY_REASON, reason);
        instance.ingress().post(new IngressEvent(EventIngressKeys.MOB_DESPAWN, mobId, payload));
    }

    private static String attackerOf(EntityDamageEvent event) {
        DamageSource source = event.getDamageSource();
        Entity causing = source == null ? null : source.getCausingEntity();
        if (causing == null && event instanceof EntityDamageByEntityEvent byEntity) {
            causing = byEntity.getDamager();
        }
        return causing == null ? "" : causing.getUniqueId().toString();
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    static final class MythicDespawnCalls implements Listener {

        private final FlowMobListener owner;

        MythicDespawnCalls(FlowMobListener owner) {
            this.owner = owner;
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onDespawn(MythicMobDespawnEvent event) {
            Entity raw = event.getEntity();
            if (!(raw instanceof LivingEntity entity)) {
                return;
            }
            DungeonInstance instance = owner.registry.get(entity.getWorld().getName());
            if (instance == null) {
                return;
            }
            var mobType = event.getMobType();
            String internalName = mobType == null ? "" : mobType.getInternalName();
            owner.post(instance, entity,
                    MobIdentity.prefixed(MobIdentity.SOURCE_MYTHICMOBS, internalName),
                    MobIdentity.SOURCE_MYTHICMOBS, "plugin");
        }
    }

    static final class EliteRemoveCalls implements Listener {

        private final FlowMobListener owner;

        EliteRemoveCalls(FlowMobListener owner) {
            this.owner = owner;
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onRemove(EliteMobRemoveEvent event) {
            Entity raw = event.getEntity();
            if (!(raw instanceof LivingEntity entity)) {
                return;
            }
            DungeonInstance instance = owner.registry.get(entity.getWorld().getName());
            if (instance == null) {
                return;
            }
            var elite = event.getEliteMobEntity();
            String name = MobIdentity.eliteMobsName(entity);
            if (name == null) {
                name = elite == null || elite.getName() == null ? "" : MiniMessages.plainText(elite.getName());
            }
            owner.post(instance, entity,
                    MobIdentity.prefixed(MobIdentity.SOURCE_ELITEMOBS, name),
                    MobIdentity.SOURCE_ELITEMOBS, "plugin");
        }
    }

    static final class CitizensDespawnCalls implements Listener {

        private final FlowMobListener owner;

        CitizensDespawnCalls(FlowMobListener owner) {
            this.owner = owner;
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onDespawn(NPCDespawnEvent event) {
            var npc = event.getNPC();
            Entity raw = npc == null ? null : npc.getEntity();
            if (!(raw instanceof LivingEntity entity)) {
                return;
            }
            DungeonInstance instance = owner.registry.get(entity.getWorld().getName());
            if (instance == null) {
                return;
            }
            String name = npc.getName() == null ? "" : npc.getName();
            owner.post(instance, entity,
                    MobIdentity.PREFIX_CITIZENS + MobIdentity.entityTypeLower(entity) + ":" + name,
                    MobIdentity.SOURCE_CITIZENS, "plugin");
        }
    }

    public static List<Listener> sources(InstanceRegistry registry) {
        FlowMobListener owner = new FlowMobListener(registry);
        List<Listener> listeners = new ArrayList<>();
        listeners.add(owner);
        if (Bukkit.getPluginManager().isPluginEnabled("MythicMobs")) {
            listeners.add(new MythicDespawnCalls(owner));
        }
        if (Bukkit.getPluginManager().isPluginEnabled("EliteMobs")) {
            listeners.add(new EliteRemoveCalls(owner));
        }
        if (Bukkit.getPluginManager().isPluginEnabled("Citizens")) {
            listeners.add(new CitizensDespawnCalls(owner));
        }
        return listeners;
    }
}
