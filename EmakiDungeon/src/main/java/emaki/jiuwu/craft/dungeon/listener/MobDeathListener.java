package emaki.jiuwu.craft.dungeon.listener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;

import com.magmaguy.elitemobs.api.EliteMobDeathEvent;

import emaki.jiuwu.craft.dungeon.flow.EventIngressKeys;
import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.dungeon.flow.MobDeathDeduplicator;
import emaki.jiuwu.craft.dungeon.flow.MobDeathReport;
import emaki.jiuwu.craft.dungeon.flow.MobIdentity;
import emaki.jiuwu.craft.dungeon.flow.MobOrigin;
import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;
import emaki.jiuwu.craft.dungeon.instance.EventIngress.IngressEvent;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceRegistry;
import emaki.jiuwu.craft.mobs.api.event.EmakiMobDeathEvent;
import io.lumine.mythic.bukkit.events.MythicMobDeathEvent;
import net.citizensnpcs.api.event.NPCDeathEvent;

public final class MobDeathListener implements Listener {

    private final InstanceRegistry registry;
    private final MobDeathDeduplicator deduplicator = new MobDeathDeduplicator();

    public MobDeathListener(InstanceRegistry registry) {
        this.registry = registry;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity instanceof Player) {
            return;
        }
        DungeonInstance instance = registry.get(entity.getWorld().getName());
        if (instance == null || MobIdentity.managed(entity)) {
            return;
        }
        if (!deduplicator.accept(entity.getUniqueId())) {
            return;
        }
        post(instance, report(instance, entity, MobIdentity.SOURCE_VANILLA,
                MobIdentity.vanillaMobId(entity), MobIdentity.displayName(entity), "", false,
                entity.getKiller(), dropIds(event.getDrops())));
    }

    void post(DungeonInstance instance, MobDeathReport report) {
        Map<String, Object> payload = new HashMap<>();
        payload.put(EventIngressKeys.KEY_ENTITY, report.entityId());
        payload.put(EventIngressKeys.KEY_MOB_DEATH, report);
        instance.ingress().post(new IngressEvent(EventIngressKeys.MOB_DEATH, report.mobId(), payload));
    }

    MobDeathReport report(DungeonInstance instance, LivingEntity entity, String source, String mobId,
            String mobName, String level, boolean boss, LivingEntity killer, String drops) {
        MobOrigin origin = originOf(instance, entity.getUniqueId());
        Location location = entity.getLocation();
        return new MobDeathReport(entity.getUniqueId(), mobId, source, MobIdentity.entityType(entity),
                mobName, level,
                killer == null ? null : killer.getUniqueId(),
                MobIdentity.entityType(killer),
                origin == null ? "" : origin.spawnId(),
                origin == null || !origin.fromWave() ? "" : String.valueOf(origin.waveIndex()),
                boss || (origin != null && origin.boss()),
                format(location.getX()), format(location.getY()), format(location.getZ()), drops);
    }

    private static MobOrigin originOf(DungeonInstance instance, UUID entityId) {
        var runtime = instance.flowRuntime();
        return runtime == null ? null : runtime.mobOriginOf(entityId);
    }

    private static String dropIds(List<ItemStack> drops) {
        List<String> ids = new ArrayList<>();
        for (ItemStack stack : drops) {
            ids.add(MobIdentity.dropId(stack));
        }
        return String.join(",", ids);
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    static final class EmakiMobsCalls implements Listener {

        private final MobDeathListener owner;

        EmakiMobsCalls(MobDeathListener owner) {
            this.owner = owner;
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onMobDeath(EmakiMobDeathEvent event) {
            LivingEntity entity = event.getEntity();
            DungeonInstance instance = owner.registry.get(entity.getWorld().getName());
            if (instance == null || !owner.deduplicator.accept(entity.getUniqueId())) {
                return;
            }
            owner.post(instance, owner.report(instance, entity, MobIdentity.SOURCE_EMAKIMOBS,
                    MobIdentity.prefixed(MobIdentity.SOURCE_EMAKIMOBS, event.getMobId()),
                    MobIdentity.displayName(entity), "", false, event.getKiller(), ""));
        }
    }

    static final class MythicCalls implements Listener {

        private final MobDeathListener owner;

        MythicCalls(MobDeathListener owner) {
            this.owner = owner;
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onMobDeath(MythicMobDeathEvent event) {
            Entity raw = event.getEntity();
            if (!(raw instanceof LivingEntity entity)) {
                return;
            }
            DungeonInstance instance = owner.registry.get(entity.getWorld().getName());
            if (instance == null || !owner.deduplicator.accept(entity.getUniqueId())) {
                return;
            }
            var mobType = event.getMobType();
            String internalName = mobType == null ? "" : mobType.getInternalName();
            owner.post(instance, owner.report(instance, entity, MobIdentity.SOURCE_MYTHICMOBS,
                    MobIdentity.prefixed(MobIdentity.SOURCE_MYTHICMOBS, internalName),
                    MobIdentity.displayName(entity),
                    String.format(Locale.ROOT, "%.0f", event.getMobLevel()),
                    false, event.getKiller(), dropIds(event.getDrops())));
        }
    }

    static final class EliteMobsCalls implements Listener {

        private final MobDeathListener owner;

        EliteMobsCalls(MobDeathListener owner) {
            this.owner = owner;
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onMobDeath(EliteMobDeathEvent event) {
            Entity raw = event.getEntity();
            if (!(raw instanceof LivingEntity entity)) {
                return;
            }
            DungeonInstance instance = owner.registry.get(entity.getWorld().getName());
            if (instance == null || !owner.deduplicator.accept(entity.getUniqueId())) {
                return;
            }
            var elite = event.getEliteEntity();
            String name = MobIdentity.eliteMobsName(entity);
            if (name == null) {
                name = elite == null || elite.getName() == null ? "" : MiniMessages.plainText(elite.getName());
            }
            var deathEvent = event.getEntityDeathEvent();
            owner.post(instance, owner.report(instance, entity, MobIdentity.SOURCE_ELITEMOBS,
                    MobIdentity.prefixed(MobIdentity.SOURCE_ELITEMOBS, name),
                    MobIdentity.displayName(entity), "", false, entity.getKiller(),
                    deathEvent == null ? "" : dropIds(deathEvent.getDrops())));
        }
    }

    static final class CitizensCalls implements Listener {

        private final MobDeathListener owner;

        CitizensCalls(MobDeathListener owner) {
            this.owner = owner;
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onMobDeath(NPCDeathEvent event) {
            var npc = event.getNPC();
            Entity raw = npc == null ? null : npc.getEntity();
            if (!(raw instanceof LivingEntity entity)) {
                return;
            }
            DungeonInstance instance = owner.registry.get(entity.getWorld().getName());
            if (instance == null || !owner.deduplicator.accept(entity.getUniqueId())) {
                return;
            }
            String name = npc.getName() == null ? "" : npc.getName();
            owner.post(instance, owner.report(instance, entity, MobIdentity.SOURCE_CITIZENS,
                    MobIdentity.PREFIX_CITIZENS + MobIdentity.entityTypeLower(entity) + ":" + name,
                    MobIdentity.displayName(entity), "", false, entity.getKiller(),
                    dropIds(event.getDrops())));
        }
    }

    public static List<Listener> sources(InstanceRegistry registry) {
        MobDeathListener owner = new MobDeathListener(registry);
        List<Listener> listeners = new ArrayList<>();
        listeners.add(owner);
        if (Bukkit.getPluginManager().isPluginEnabled("EmakiMobs")) {
            listeners.add(new EmakiMobsCalls(owner));
        }
        if (Bukkit.getPluginManager().isPluginEnabled("MythicMobs")) {
            listeners.add(new MythicCalls(owner));
        }
        if (Bukkit.getPluginManager().isPluginEnabled("EliteMobs")) {
            listeners.add(new EliteMobsCalls(owner));
        }
        if (Bukkit.getPluginManager().isPluginEnabled("Citizens")) {
            listeners.add(new CitizensCalls(owner));
        }
        return listeners;
    }
}
