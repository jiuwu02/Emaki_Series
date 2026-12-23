package emaki.jiuwu.craft.dungeon.flow;

import com.magmaguy.elitemobs.mobconstructor.custombosses.CustomBossEntity;

import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.mobs.api.EmakiMobsApi;
import io.lumine.mythic.api.exceptions.InvalidMobTypeException;
import io.lumine.mythic.bukkit.MythicBukkit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import net.citizensnpcs.api.CitizensAPI;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;

public final class MobSource {

    public record SpawnResult(boolean success, List<LivingEntity> spawned) {
    }

    private interface MobBridge {

        LivingEntity spawn(Location location, String sourceId) throws InvalidMobTypeException;
    }

    private static final String FALLBACK_TYPE = "ZOMBIE";

    private final DebugLoggerAccess debug;
    private final Map<String, MobBridge> bridges = new LinkedHashMap<>();

    public MobSource(DebugLoggerAccess debug) {
        this.debug = debug;
        bridges.put(MobIdentity.PREFIX_MYTHICMOBS, MythicCalls::spawn);
        bridges.put(MobIdentity.PREFIX_EMAKIMOBS, MobsCalls::spawn);
        bridges.put(MobIdentity.PREFIX_ELITEMOBS, EliteMobsCalls::spawn);
        bridges.put(MobIdentity.PREFIX_CITIZENS, CitizensCalls::spawn);
    }

    public SpawnResult spawn(String instanceId, FlowPoint point, String mobId, int count) {
        World world = Bukkit.getWorld(instanceId);
        if (world == null || mobId == null || mobId.isBlank()) {
            return new SpawnResult(false, List.of());
        }
        Location location = new Location(world, point.x(), point.y(), point.z(), point.yaw(), point.pitch());
        List<LivingEntity> spawned = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            LivingEntity entity = spawnOne(location, mobId);
            if (entity != null) {
                spawned.add(entity);
            }
        }
        return new SpawnResult(!spawned.isEmpty(), spawned);
    }

    private LivingEntity spawnOne(Location location, String mobId) {
        int separator = mobId.indexOf(':');
        if (separator < 0) {
            return spawnVanilla(location, mobId, mobId.toUpperCase(Locale.ROOT));
        }
        String prefix = mobId.substring(0, separator + 1);
        String sourceId = mobId.substring(separator + 1);
        if (MobIdentity.PREFIX_VANILLA.equals(prefix)) {
            return spawnVanilla(location, mobId, sourceId.toUpperCase(Locale.ROOT));
        }
        MobBridge bridge = bridges.get(prefix);
        if (bridge == null) {
            logFailure(prefix, mobId, "unregistered_prefix");
            return null;
        }
        LivingEntity entity = invoke(bridge, location, sourceId, prefix, mobId);
        return entity != null ? entity : spawnVanilla(location, mobId, FALLBACK_TYPE);
    }

    private LivingEntity invoke(MobBridge bridge, Location location,
            String sourceId, String prefix, String mobId) {
        try {
            LivingEntity entity = bridge.spawn(location, sourceId);
            if (entity == null) {
                logFailure(prefix, mobId, "source_returned_nothing");
            }
            return entity;
        } catch (Throwable throwable) {
            logFailure(prefix, mobId, String.valueOf(throwable));
            return null;
        }
    }

    private void logFailure(String prefix, String mobId, String reason) {
        debug.log("dungeon", (UUID) null, "mob_spawn_failed", Map.of(
                "source", prefix,
                "mobId", mobId,
                "reason", reason));
    }

    private LivingEntity spawnVanilla(Location location, String mobId, String entityType) {
        try {
            EntityType type = EntityType.valueOf(entityType);
            if (!type.isAlive() || !type.isSpawnable()) {
                logFailure(MobIdentity.PREFIX_VANILLA, mobId, "type_not_spawnable");
                return null;
            }
            return (LivingEntity) location.getWorld().spawnEntity(location, type);
        } catch (IllegalArgumentException | ClassCastException exception) {
            logFailure(MobIdentity.PREFIX_VANILLA, mobId, String.valueOf(exception));
            return null;
        }
    }

    private static final class MythicCalls {

        private static LivingEntity spawn(Location location, String mythicId) throws InvalidMobTypeException {
            var helper = MythicBukkit.inst().getAPIHelper();
            var spawned = helper.spawnMythicMob(mythicId, location);
            return spawned instanceof LivingEntity living ? living : null;
        }
    }

    private static final class MobsCalls {

        private static LivingEntity spawn(Location location, String mobsId) {
            return EmakiMobsApi.operations()
                    .spawn(location, mobsId)
                    .orElse(null);
        }
    }

    private static final class EliteMobsCalls {

        private static LivingEntity spawn(Location location, String bossName) {
            CustomBossEntity boss = CustomBossEntity.createCustomBossEntity(bossName);
            if (boss == null) {
                return null;
            }
            boss.setSpawnLocation(location);
            boss.spawn(true);
            return boss.getLivingEntity();
        }
    }

    private static final class CitizensCalls {

        private static LivingEntity spawn(Location location, String descriptor) {
            int separator = descriptor.indexOf(':');
            if (separator <= 0 || separator == descriptor.length() - 1) {
                return null;
            }
            String typeName = descriptor.substring(0, separator).toUpperCase(Locale.ROOT);
            String npcName = descriptor.substring(separator + 1);
            EntityType type = EntityType.valueOf(typeName);
            var npc = CitizensAPI.getNPCRegistry().createNPC(type, npcName);
            npc.setProtected(false);
            if (!npc.spawn(location)) {
                return null;
            }
            return npc.getEntity() instanceof LivingEntity living ? living : null;
        }
    }
}
