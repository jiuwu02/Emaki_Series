package emaki.jiuwu.craft.dungeon.flow;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import emaki.jiuwu.craft.dungeon.flow.FlowModules.BlockInteractionDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.BoundaryZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.BuffZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.CheckpointDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.CheckpointShopDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.DamageModifierDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.EffectZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.ExitPointDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.FxDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.GateDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.HealZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.HintDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.ItemInteractionDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.KillStreakDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.KillTargetDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.LootChestDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.MechanismDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.MobCapDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.MobModifierDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.OptionDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.RespawnPointDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.RewardDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.RoomDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.RoomTimerDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.ShieldZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.SpawnPointDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.SpawnPointModuleDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.SpectatorZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.TeleportZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.TempItemDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.TimeScaleDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.TriggerZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.VariableZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.WeatherControlDef;

public final class FlowDefinition {

    private SpawnPointDef spawnPoint;
    private int lowHealthPercent = 30;
    private final Map<String, CheckpointDef> checkpoints = new LinkedHashMap<>();
    private final Map<String, RespawnPointDef> respawnPoints = new LinkedHashMap<>();
    private final Map<String, ExitPointDef> exitPoints = new LinkedHashMap<>();
    private final Map<String, GateDef> gates = new LinkedHashMap<>();
    private final Map<String, SpawnPointModuleDef> spawnPoints = new LinkedHashMap<>();
    private final Map<String, TriggerZoneDef> triggerZones = new LinkedHashMap<>();
    private final Map<String, BlockInteractionDef> blockInteractions = new LinkedHashMap<>();
    private final Map<String, RewardDef> rewards = new LinkedHashMap<>();
    private final Map<String, OptionDef> options = new LinkedHashMap<>();
    private final Map<String, HintDef> hints = new LinkedHashMap<>();
    private final Map<String, TeleportZoneDef> teleportZones = new LinkedHashMap<>();
    private final Map<String, BoundaryZoneDef> boundaryZones = new LinkedHashMap<>();
    private final Map<String, EffectZoneDef> effectZones = new LinkedHashMap<>();
    private final Map<String, MechanismDef> mechanisms = new LinkedHashMap<>();
    private final Map<String, RoomTimerDef> roomTimers = new LinkedHashMap<>();
    private final Map<String, KillTargetDef> killTargets = new LinkedHashMap<>();
    private final Map<String, ItemInteractionDef> itemInteractions = new LinkedHashMap<>();
    private final Map<String, FxDef> fxPoints = new LinkedHashMap<>();
    private final Map<String, TempItemDef> tempItems = new LinkedHashMap<>();
    private final Map<String, DamageModifierDef> damageModifiers = new LinkedHashMap<>();
    private final Map<String, HealZoneDef> healZones = new LinkedHashMap<>();
    private final Map<String, BuffZoneDef> buffZones = new LinkedHashMap<>();
    private final Map<String, ShieldZoneDef> shieldZones = new LinkedHashMap<>();
    private final Map<String, MobModifierDef> mobModifiers = new LinkedHashMap<>();
    private final Map<String, LootChestDef> lootChests = new LinkedHashMap<>();
    private final Map<String, CheckpointShopDef> checkpointShops = new LinkedHashMap<>();
    private final Map<String, VariableZoneDef> variableZones = new LinkedHashMap<>();
    private final Map<String, SpectatorZoneDef> spectatorZones = new LinkedHashMap<>();
    private final Map<String, TimeScaleDef> timeScales = new LinkedHashMap<>();
    private final Map<String, WeatherControlDef> weatherControls = new LinkedHashMap<>();
    private final Map<String, MobCapDef> mobCaps = new LinkedHashMap<>();
    private final Map<String, KillStreakDef> killStreaks = new LinkedHashMap<>();
    private final List<RoomDef> rooms = new ArrayList<>();

    public SpawnPointDef spawnPoint() {
        return spawnPoint;
    }

    public int lowHealthPercent() {
        return lowHealthPercent;
    }

    void setLowHealthPercent(int lowHealthPercent) {
        this.lowHealthPercent = Math.max(1, Math.min(100, lowHealthPercent));
    }

    public Map<String, CheckpointDef> checkpoints() {
        return checkpoints;
    }

    public Map<String, RespawnPointDef> respawnPoints() {
        return respawnPoints;
    }

    public Map<String, ExitPointDef> exitPoints() {
        return exitPoints;
    }

    public Map<String, GateDef> gates() {
        return gates;
    }

    public Map<String, SpawnPointModuleDef> spawnPoints() {
        return spawnPoints;
    }

    public Map<String, TriggerZoneDef> triggerZones() {
        return triggerZones;
    }

    public Map<String, BlockInteractionDef> blockInteractions() {
        return blockInteractions;
    }

    public Map<String, RewardDef> rewards() {
        return rewards;
    }

    public Map<String, OptionDef> options() {
        return options;
    }

    public Map<String, HintDef> hints() {
        return hints;
    }

    public Map<String, TeleportZoneDef> teleportZones() {
        return teleportZones;
    }

    public Map<String, BoundaryZoneDef> boundaryZones() {
        return boundaryZones;
    }

    public Map<String, EffectZoneDef> effectZones() {
        return effectZones;
    }

    public Map<String, MechanismDef> mechanisms() {
        return mechanisms;
    }

    public Map<String, RoomTimerDef> roomTimers() {
        return roomTimers;
    }

    public Map<String, KillTargetDef> killTargets() {
        return killTargets;
    }

    public Map<String, ItemInteractionDef> itemInteractions() {
        return itemInteractions;
    }

    public Map<String, FxDef> fxPoints() {
        return fxPoints;
    }

    public Map<String, TempItemDef> tempItems() {
        return tempItems;
    }

    public List<RoomDef> rooms() {
        return List.copyOf(rooms);
    }

    public Map<String, DamageModifierDef> damageModifiers() {
        return damageModifiers;
    }

    public Map<String, HealZoneDef> healZones() {
        return healZones;
    }

    public Map<String, BuffZoneDef> buffZones() {
        return buffZones;
    }

    public Map<String, ShieldZoneDef> shieldZones() {
        return shieldZones;
    }

    public Map<String, MobModifierDef> mobModifiers() {
        return mobModifiers;
    }

    public Map<String, LootChestDef> lootChests() {
        return lootChests;
    }

    public Map<String, CheckpointShopDef> checkpointShops() {
        return checkpointShops;
    }

    public Map<String, VariableZoneDef> variableZones() {
        return variableZones;
    }

    public Map<String, SpectatorZoneDef> spectatorZones() {
        return spectatorZones;
    }

    public Map<String, TimeScaleDef> timeScales() {
        return timeScales;
    }

    public Map<String, WeatherControlDef> weatherControls() {
        return weatherControls;
    }

    public Map<String, MobCapDef> mobCaps() {
        return mobCaps;
    }

    public Map<String, KillStreakDef> killStreaks() {
        return killStreaks;
    }

    void setSpawnPoint(SpawnPointDef spawnPoint) {
        this.spawnPoint = spawnPoint;
    }

    void addRooms(List<RoomDef> roomDefs) {
        rooms.addAll(roomDefs);
    }

    public List<String> allModuleIds() {
        List<String> ids = new ArrayList<>();
        if (spawnPoint != null) {
            ids.add(spawnPoint.head().id());
        }
        addKeys(ids, checkpoints);
        addKeys(ids, respawnPoints);
        addKeys(ids, exitPoints);
        addKeys(ids, gates);
        addKeys(ids, spawnPoints);
        addKeys(ids, triggerZones);
        addKeys(ids, blockInteractions);
        addKeys(ids, rewards);
        addKeys(ids, options);
        addKeys(ids, hints);
        addKeys(ids, teleportZones);
        addKeys(ids, boundaryZones);
        addKeys(ids, effectZones);
        addKeys(ids, mechanisms);
        addKeys(ids, roomTimers);
        addKeys(ids, killTargets);
        addKeys(ids, itemInteractions);
        addKeys(ids, fxPoints);
        addKeys(ids, tempItems);
        addKeys(ids, damageModifiers);
        addKeys(ids, healZones);
        addKeys(ids, buffZones);
        addKeys(ids, shieldZones);
        addKeys(ids, mobModifiers);
        addKeys(ids, lootChests);
        addKeys(ids, checkpointShops);
        addKeys(ids, variableZones);
        addKeys(ids, spectatorZones);
        addKeys(ids, timeScales);
        addKeys(ids, weatherControls);
        addKeys(ids, mobCaps);
        addKeys(ids, killStreaks);
        for (RoomDef room : rooms) {
            ids.add(room.id());
        }
        return ids;
    }

    public boolean validate() {
        List<String> ids = allModuleIds();
        return ids.size() == ids.stream().distinct().count();
    }

    private static void addKeys(List<String> ids, Map<String, ?> source) {
        ids.addAll(source.keySet());
    }
}
