package emaki.jiuwu.craft.dungeon.flow;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;
import emaki.jiuwu.craft.dungeon.instance.EventIngress;
import emaki.jiuwu.craft.dungeon.instance.InstanceState;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceRegistry;
import emaki.jiuwu.craft.dungeon.team.TeamAccess;

public final class RegionTracker {

    private static final long PERIOD_TICKS = 10L;
    private static final double POINT_RADIUS = 2.0D;

    private final Plugin plugin;
    private final EmakiScheduling dispatcher;
    private final InstanceRegistry registry;

    private final Map<String, Boolean> presence = new HashMap<>();
    private final Map<String, Integer> lastRange = new HashMap<>();
    private final Map<String, Integer> lastTeamRange = new HashMap<>();
    private final Map<String, Long> lastEffectAt = new HashMap<>();

    private TaskToken task = TaskToken.UNAVAILABLE;

    private volatile DebugLoggerAccess debug;

    public RegionTracker(Plugin plugin, EmakiScheduling dispatcher, InstanceRegistry registry) {
        this.plugin = plugin;
        this.dispatcher = dispatcher;
        this.registry = registry;
    }

    public void bindDebug(DebugLoggerAccess debug) {
        this.debug = debug;
    }

    public void start() {
        task = dispatcher.runGlobalTimer(plugin, this::sweep, PERIOD_TICKS, PERIOD_TICKS);
    }

    public void shutdown() {
        task.cancel();
    }

    private void sweep() {
        Set<String> activeBases = new HashSet<>();
        Set<String> activeInstances = new HashSet<>();
        for (DungeonInstance instance : registry.all()) {
            if (instance.state() != InstanceState.RUNNING || instance.flowRuntime() == null) {
                continue;
            }
            World world = Bukkit.getWorld(instance.instanceId());
            if (world == null) {
                continue;
            }
            FlowRuntime runtime = instance.flowRuntime();
            activeInstances.add(instance.instanceId());
            List<Player> players = world.getPlayers();
            for (Player player : players) {
                trackPlayer(runtime, players, player, activeBases);
            }
            trackSpawnTeams(runtime, players);
        }
        presence.keySet().removeIf(key -> !activeBases.contains(baseOf(key)));
        lastRange.keySet().removeIf(key -> !activeBases.contains(baseOf(key)));
        lastEffectAt.keySet().removeIf(key -> !activeBases.contains(baseOf(key)));
        lastTeamRange.keySet().removeIf(key -> !activeInstances.contains(baseOf(key)));
    }

    private static String baseOf(String key) {
        int index = key.indexOf(':');
        return index < 0 ? key : key.substring(0, index);
    }

    private void trackPlayer(FlowRuntime runtime, List<Player> players, Player player, Set<String> activeBases) {
        Location location = player.getLocation();
        double x = location.getX();
        double y = location.getY();
        double z = location.getZ();
        FlowDefinition definition = runtime.definition();
        Map<String, Boolean> now = new HashMap<>();
        String base = runtime.instance().instanceId() + '|' + player.getUniqueId();
        activeBases.add(base);

        for (String zoneId : definition.triggerZones().keySet()) {
            FlowRegion region = definition.triggerZones().get(zoneId).region();
            zoneTransition(runtime, player, zoneId, region != null && region.contains(x, y, z), now, base);
        }
        for (String zoneId : definition.checkpoints().keySet()) {
            FlowModules.CheckpointDef checkpoint = definition.checkpoints().get(zoneId);
            FlowRegion region = checkpoint.region() != null
                    ? checkpoint.region()
                    : (checkpoint.point() == null ? null : pointRegion(checkpoint.point()));
            zoneTransition(runtime, player, zoneId, region != null && region.contains(x, y, z), now, base);
        }
        for (String zoneId : definition.teleportZones().keySet()) {
            FlowRegion region = definition.teleportZones().get(zoneId).region();
            zoneTransition(runtime, player, zoneId, region != null && region.contains(x, y, z), now, base);
        }
        for (String zoneId : definition.boundaryZones().keySet()) {
            FlowRegion region = definition.boundaryZones().get(zoneId).region();
            zoneTransition(runtime, player, zoneId, region != null && region.contains(x, y, z), now, base);
        }
        for (String zoneId : definition.effectZones().keySet()) {
            FlowRegion region = definition.effectZones().get(zoneId).region();
            boolean present = region != null && region.contains(x, y, z);
            zoneTransition(runtime, player, zoneId, present, now, base);
            periodicTick(runtime, player, zoneId, present,
                    definition.effectZones().get(zoneId).intervalTicks(), "effect_tick", base);
        }
        for (String zoneId : definition.healZones().keySet()) {
            FlowModules.HealZoneDef zone = definition.healZones().get(zoneId);
            boolean present = zone.region() != null && zone.region().contains(x, y, z);
            zoneTransition(runtime, player, zoneId, present, now, base);
            periodicTick(runtime, player, zoneId, present, zone.intervalTicks(), "heal_tick", base);
        }
        for (String zoneId : definition.buffZones().keySet()) {
            FlowModules.BuffZoneDef zone = definition.buffZones().get(zoneId);
            boolean present = zone.region() != null && zone.region().contains(x, y, z);
            zoneTransition(runtime, player, zoneId, present, now, base);
            periodicTick(runtime, player, zoneId, present, zone.intervalTicks(), "buff_tick", base);
        }
        for (String zoneId : definition.shieldZones().keySet()) {
            FlowModules.ShieldZoneDef zone = definition.shieldZones().get(zoneId);
            boolean present = zone.region() != null && zone.region().contains(x, y, z);
            zoneTransition(runtime, player, zoneId, present, now, base);
            periodicTick(runtime, player, zoneId, present, zone.intervalTicks(), "shield_tick", base);
        }
        for (String zoneId : definition.variableZones().keySet()) {
            FlowRegion region = definition.variableZones().get(zoneId).region();
            zoneTransition(runtime, player, zoneId, region != null && region.contains(x, y, z), now, base);
        }
        for (String zoneId : definition.roomTimers().keySet()) {
            FlowRegion region = definition.roomTimers().get(zoneId).region();
            zoneTransition(runtime, player, zoneId, region != null && region.contains(x, y, z), now, base);
        }
        for (FlowModules.RoomDef room : definition.rooms()) {
            zoneTransition(runtime, player, room.id(),
                    room.region() != null && room.region().contains(x, y, z), now, base);
        }
        for (String optionId : definition.options().keySet()) {
            FlowModules.OptionDef option = definition.options().get(optionId);
            FlowPoint point = option.point();
            boolean present = point != null && distanceSquared(point, x, y, z) <= POINT_RADIUS * POINT_RADIUS;
            zoneTransition(runtime, player, optionId, present, now, base);
        }
        for (String exitId : definition.exitPoints().keySet()) {
            FlowModules.ExitPointDef exitPoint = definition.exitPoints().get(exitId);
            FlowPoint point = exitPoint.point();
            boolean present = point != null && distanceSquared(point, x, y, z) <= POINT_RADIUS * POINT_RADIUS;
            zoneTransition(runtime, player, exitId, present, now, base);
        }
        for (String spawnId : definition.spawnPoints().keySet()) {
            FlowModules.SpawnPointModuleDef spawnPoint = definition.spawnPoints().get(spawnId);
            if (!spawnPoint.head().enabled() || !"player".equals(spawnPoint.trigger().actor())) {
                continue;
            }
            int count = 0;
            double rangeSquared = (double) spawnPoint.trigger().range() * spawnPoint.trigger().range();
            FlowPoint center = spawnPoint.point();
            for (Player member : players) {
                Location memberLocation = member.getLocation();
                double dx = memberLocation.getX() - center.x();
                double dy = memberLocation.getY() - center.y();
                double dz = memberLocation.getZ() - center.z();
                if (dx * dx + dy * dy + dz * dz <= rangeSquared) {
                    count++;
                }
            }
            String rangeKey = base + ":" + spawnId;
            int previous = lastRange.getOrDefault(rangeKey, 0);
            lastRange.put(rangeKey, count);
            if (previous < spawnPoint.trigger().minPlayers() && count >= spawnPoint.trigger().minPlayers()) {
                Map<String, Object> payload = basePayload(player);
                payload.put(Facts.RANGE_PLAYERS, count);
                runtime.instance().ingress().post(
                        new EventIngress.IngressEvent(
                                EventIngressKeys.RANGE, spawnId, payload));
            }
        }

        String prefix = base + ":";
        presence.keySet().removeIf(key -> key.startsWith(prefix) && !now.containsKey(key.substring(prefix.length())));
        for (Map.Entry<String, Boolean> entry : now.entrySet()) {
            presence.put(prefix + entry.getKey(), entry.getValue());
        }
    }

    private void trackSpawnTeams(FlowRuntime runtime, List<Player> players) {
        String instanceId = runtime.instance().instanceId();
        for (Map.Entry<String, FlowModules.SpawnPointModuleDef> entry
                : runtime.definition().spawnPoints().entrySet()) {
            FlowModules.SpawnPointModuleDef spawnPoint = entry.getValue();
            if (!spawnPoint.head().enabled() || !"team".equals(spawnPoint.trigger().actor())) {
                continue;
            }
            double rangeSquared = (double) spawnPoint.trigger().range() * spawnPoint.trigger().range();
            FlowPoint center = spawnPoint.point();
            Map<String, Integer> counts = new HashMap<>();
            Map<String, UUID> anchors = new HashMap<>();
            for (Player member : players) {
                Location location = member.getLocation();
                double dx = location.getX() - center.x();
                double dy = location.getY() - center.y();
                double dz = location.getZ() - center.z();
                if (dx * dx + dy * dy + dz * dz > rangeSquared) {
                    continue;
                }
                String groupKey = teamKeyOf(member.getUniqueId());
                counts.merge(groupKey, 1, Integer::sum);
                anchors.putIfAbsent(groupKey, member.getUniqueId());
            }
            for (Map.Entry<String, Integer> group : counts.entrySet()) {
                String rangeKey = instanceId + ":" + entry.getKey() + ":" + group.getKey();
                int previous = lastTeamRange.getOrDefault(rangeKey, 0);
                lastTeamRange.put(rangeKey, group.getValue());
                if (previous < spawnPoint.trigger().minPlayers()
                        && group.getValue() >= spawnPoint.trigger().minPlayers()) {
                    Map<String, Object> payload = new HashMap<>();
                    payload.put(EventIngressKeys.KEY_PLAYER, anchors.get(group.getKey()));
                    payload.put(Facts.RANGE_PLAYERS, group.getValue());
                    runtime.instance().ingress().post(
                            new EventIngress.IngressEvent(
                                    EventIngressKeys.RANGE, entry.getKey(), payload));
                }
            }
        }
    }

    private String teamKeyOf(UUID playerId) {
        var team = TeamAccess.of(playerId);
        return team.isEmpty() ? "self:" + playerId : "party:" + team.teamId();
    }

    private void periodicTick(FlowRuntime runtime, Player player, String zoneId, boolean present,
            int intervalTicks, String tickKey, String base) {
        if (!present) {
            return;
        }
        String key = base + ":" + zoneId + ":" + tickKey;
        long nowMillis = System.currentTimeMillis();
        long last = lastEffectAt.getOrDefault(key, 0L);
        if (nowMillis - last < Math.max(1, intervalTicks) * 50L) {
            return;
        }
        lastEffectAt.put(key, nowMillis);
        Map<String, Object> payload = basePayload(player);
        payload.put(Facts.REGION_ENTERED, true);
        payload.put(tickKey, true);
        runtime.instance().ingress().post(
                new EventIngress.IngressEvent(EventIngressKeys.ZONE, zoneId, payload));
    }

    private void zoneTransition(FlowRuntime runtime, Player player, String zoneId, boolean present,
            Map<String, Boolean> now, String base) {
        String key = base + ":" + zoneId;
        boolean previous = presence.getOrDefault(key, false);
        now.put(zoneId, present);
        if (present == previous) {
            return;
        }
        Map<String, Object> payload = basePayload(player);
        if (present) {
            payload.put(Facts.REGION_ENTERED, true);
        } else {
            payload.put(Facts.REGION_LEFT, true);
        }
        DebugLoggerAccess logger = debug;
        if (logger != null) {
            logger.logRaw("dungeon", (UUID) null,
                    "zone transition | instance=" + runtime.instance().instanceId()
                            + " | zone=" + zoneId + " | present=" + present);
        }
        runtime.instance().ingress().post(
                new EventIngress.IngressEvent(
                        EventIngressKeys.ZONE, zoneId, payload));
    }

    private static Map<String, Object> basePayload(Player player) {
        Map<String, Object> payload = new HashMap<>();
        payload.put(EventIngressKeys.KEY_PLAYER, player.getUniqueId());
        return payload;
    }

    private static FlowRegion pointRegion(FlowPoint point) {
        return new FlowRegion(point.x(), point.y(), point.z(), point.x(), point.y(), point.z());
    }

    private static double distanceSquared(FlowPoint point, double x, double y, double z) {
        double dx = point.x() - x;
        double dy = point.y() - y;
        double dz = point.z() - z;
        return dx * dx + dy * dy + dz * dz;
    }
}
