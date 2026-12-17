package emaki.jiuwu.craft.dungeon.flow;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import emaki.jiuwu.craft.corelib.EmakiCoreLibPlugin;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.condition.ConditionTypeRegistry;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.BlockInteractionDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.BlockStateTarget;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.BoundaryZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.BuffZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.CheckpointDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.CheckpointShopDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.DamageModifierDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.EffectZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.ExitPointDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.FxDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.GateDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.Head;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.HealZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.HintDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.ItemInteractionDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.KillStreakDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.KillTargetDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.LootChestDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.MechanismDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.MobCapDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.MobModifierDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.MobSpawnRef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.OptionCase;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.OptionDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.RespawnPointDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.RewardDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.RoomDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.RoomTimerDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.ShieldZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.ShopItem;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.SpawnPointDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.SpawnPointModuleDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.SpectatorZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.TeleportZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.TempItemDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.TimeScaleDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.TriggerLimits;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.TriggerSpec;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.TriggerZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.VariableZoneDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.WaveDef;
import emaki.jiuwu.craft.dungeon.flow.FlowModules.WeatherControlDef;

public final class FlowLoader {

    private static final double COORD_LIMIT = 30_000_000.0D;

    private static final Set<String> ACTION_TYPES = Set.of(
            "hint",
            "message",
            "command",
            "teleport",
            "fx",
            "set_block",
            "open_gate",
            "spawn_wave",
            "fail",
            "complete",
            "give_temp_item",
            "damage",
            "heal",
            "give_effect",
            "set_health",
            "spawn_mob",
            "remove_mobs",
            "set_variable",
            "broadcast",
            "play_sound",
            "set_time",
            "set_weather",
            "add_score",
            "teleport_all");

    private final List<String> warnings = new ArrayList<>();
    private final List<FlowLoadIssue> errors = new ArrayList<>();

    public FlowDefinition load(File flowFile) {
        warnings.clear();
        errors.clear();
        YamlSection root = YamlFiles.load(flowFile);
        if (root == null || root.isEmpty()) {
            throw new IllegalArgumentException("流程文件缺失或为空");
        }
        FlowDefinition definition = new FlowDefinition();
        parseTriggerSettings(root, definition);
        parseSpawnPoint(root, definition);
        parseCheckpoints(root, definition);
        parseRespawnPoints(root, definition);
        parseExitPoints(root, definition);
        parseGates(root, definition);
        parseSpawnPoints(root, definition);
        parseTriggerZones(root, definition);
        parseBlockInteractions(root, definition);
        parseRewards(root, definition);
        parseOptions(root, definition);
        parseHints(root, definition);
        parseTeleportZones(root, definition);
        parseBoundaryZones(root, definition);
        parseEffectZones(root, definition);
        parseMechanisms(root, definition);
        parseRoomTimers(root, definition);
        parseKillTargets(root, definition);
        parseItemInteractions(root, definition);
        parseFxPoints(root, definition);
        parseTempItems(root, definition);
        parseDamageModifiers(root, definition);
        parseHealZones(root, definition);
        parseBuffZones(root, definition);
        parseShieldZones(root, definition);
        parseMobModifiers(root, definition);
        parseLootChests(root, definition);
        parseCheckpointShops(root, definition);
        parseVariableZones(root, definition);
        parseSpectatorZones(root, definition);
        parseTimeScales(root, definition);
        parseWeatherControls(root, definition);
        parseMobCaps(root, definition);
        parseKillStreaks(root, definition);
        parseRooms(root, definition);
        List<String> duplicateIds = duplicateModuleIds(definition.allModuleIds());
        if (!duplicateIds.isEmpty()) {
            throw new IllegalArgumentException("duplicate module id in flow definition: "
                    + String.join(", ", duplicateIds));
        }
        return definition;
    }

    private static List<String> duplicateModuleIds(List<String> ids) {
        Set<String> seen = new HashSet<>();
        Set<String> duplicates = new LinkedHashSet<>();
        for (String id : ids) {
            if (id != null && !seen.add(id)) {
                duplicates.add(id);
            }
        }
        return List.copyOf(duplicates);
    }

    public List<String> warnings() {
        return List.copyOf(warnings);
    }

    public List<FlowLoadIssue> errors() {
        return List.copyOf(errors);
    }

    public record FlowLoadIssue(String langKey, String detail) {
    }

    private void validateActionType(String type, String source) {
        String exact = type == null ? "" : type;
        if (exact.isEmpty() || ACTION_TYPES.contains(exact)) {
            return;
        }
        errors.add(new FlowLoadIssue("console.flow_unknown_action",
                source + " 引用了未知动作类型 type=" + type + ", 该动作在运行期不会生效"));
    }

    private void validateConditionType(String type, String source, boolean composite) {
        String normalized = type == null ? "" : type.toLowerCase(Locale.ROOT);
        if (normalized.isEmpty() || composite) {
            return;
        }
        Set<String> registered = registeredConditionIds();
        if (registered == null || registered.contains(normalized)) {
            return;
        }
        errors.add(new FlowLoadIssue("console.flow_unknown_condition",
                source + " 引用了未知条件 type=" + type + ", 该条件所在整组在运行期一律判不成立"));
    }

    private static Set<String> registeredConditionIds() {
        try {
            ConditionTypeRegistry registry = EmakiCoreLibApi
                    .requireService(EmakiCoreLibPlugin.class)
                    .conditionTypeRegistry();
            return registry == null ? null : Set.copyOf(registry.ids());
        } catch (RuntimeException | LinkageError exception) {
            return null;
        }
    }

    private void parseTriggerSettings(YamlSection root, FlowDefinition definition) {
        YamlSection section = root.getSection("trigger");
        if (section == null || section.isEmpty()) {
            return;
        }
        definition.setLowHealthPercent(section.getInt("health_percent", 30));
    }

    private void parseSpawnPoint(YamlSection root, FlowDefinition definition) {
        YamlSection section = root.getSection("spawn_point");
        if (section == null || section.isEmpty()) {
            return;
        }
        definition.setSpawnPoint(new SpawnPointDef(head(section), point(section.getSection("location")),
                conditions(section.getList("conditions"), "spawn_point.conditions"), triggerOf(section)));
    }

    private void parseCheckpoints(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "check_points").entrySet()) {
            YamlSection section = entry.getValue();
            definition.checkpoints().put(entry.getKey(), new CheckpointDef(
                    head(section),
                    section.getString("record_id", entry.getKey()),
                    section.contains("region") ? region(section.getSection("region")) : null,
                    section.contains("location") ? point(section.getSection("location")) : null,
                    section.getInt("min_players", 1),
                    conditions(section.getList("conditions"), "check_points." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseRespawnPoints(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "respawn_points").entrySet()) {
            YamlSection section = entry.getValue();
            definition.respawnPoints().put(entry.getKey(), new RespawnPointDef(
                    head(section),
                    point(section.getSection("location")),
                    section.getString("checkpoint", ""),
                    conditions(section.getList("conditions"), "respawn_points." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseExitPoints(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "exit_points").entrySet()) {
            YamlSection section = entry.getValue();
            definition.exitPoints().put(entry.getKey(), new ExitPointDef(
                    head(section),
                    point(section.getSection("location")),
                    section.getBoolean("need_confirm", true),
                    conditions(section.getList("conditions"), "exit_points." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseGates(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "gate_zones").entrySet()) {
            YamlSection section = entry.getValue();
            definition.gates().put(entry.getKey(), new GateDef(
                    head(section),
                    section.getString("gate_id", entry.getKey()),
                    regions(section.getMapList("door_regions")),
                    conditions(section.getList("conditions"), "gate_zones." + entry.getKey() + ".conditions"),
                    section.getString("logic", "AND"),
                    section.getString("open_mode", "blocks"),
                    section.contains("redstone") ? point(section.getSection("redstone")) : null,
                    triggerOf(section)
            ));
        }
    }

    private void parseSpawnPoints(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "mob_spawn_points").entrySet()) {
            YamlSection section = entry.getValue();
            List<WaveDef> waves = new ArrayList<>();
            List<?> rawWaves = section.getList("waves");
            if (rawWaves != null) {
                for (Object rawWave : rawWaves) {
                    if (rawWave instanceof Map<?, ?> waveMap) {
                        waves.add(parseWave(waveMap));
                    }
                }
            }
            definition.spawnPoints().put(entry.getKey(), new SpawnPointModuleDef(
                    head(section),
                    section.getString("spawn_id", entry.getKey()),
                    point(section.getSection("location")),
                    waves,
                    conditions(section.getList("conditions"), "mob_spawn_points." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private WaveDef parseWave(Map<?, ?> waveMap) {
        Object intervalRaw = waveMap.get("interval");
        int intervalTicks = parseTicks(String.valueOf(intervalRaw == null ? "2s" : intervalRaw));
        boolean dropLoot = !(waveMap.get("drop_loot") instanceof Boolean flag) || flag;
        List<MobSpawnRef> mobs = new ArrayList<>();
        Object mobsRaw = waveMap.get("mobs");
        if (mobsRaw instanceof List<?> mobList) {
            for (Object rawMob : mobList) {
                if (!(rawMob instanceof Map<?, ?> mobMap)) {
                    continue;
                }
                MobSpawnRef ref = parseMob(mobMap);
                if (ref != null) {
                    mobs.add(ref);
                }
            }
        }
        return new WaveDef(Math.max(1, intervalTicks), dropLoot, mobs);
    }

    private MobSpawnRef parseMob(Map<?, ?> mobMap) {
        Object rawId = mobMap.get("id");
        String mobId = rawId == null ? "" : String.valueOf(rawId);
        int count = mobMap.get("count") instanceof Number number ? number.intValue() : 1;
        int weight = mobMap.get("weight") instanceof Number number ? number.intValue() : 1;
        Object rawSource = mobMap.get("source");
        String source = mobSource(rawSource == null ? "" : String.valueOf(rawSource));
        boolean boss = mobMap.get("boss") instanceof Boolean flag && flag;
        if (mobId.isEmpty()) {
            return null;
        }
        return new MobSpawnRef(mobId, Math.max(1, count), Math.max(1, weight), source, boss);
    }

    private String mobSource(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case MobIdentity.SOURCE_VANILLA,
                    MobIdentity.SOURCE_MYTHICMOBS,
                    MobIdentity.SOURCE_EMAKIMOBS,
                    MobIdentity.SOURCE_CITIZENS,
                    MobIdentity.SOURCE_ELITEMOBS -> value;
            default -> MobIdentity.SOURCE_VANILLA;
        };
    }

    private void parseTriggerZones(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "trigger_zones").entrySet()) {
            YamlSection section = entry.getValue();
            definition.triggerZones().put(entry.getKey(), new TriggerZoneDef(
                    head(section),
                    region(section.getSection("region")),
                    section.getString("direction", "enter"),
                    conditions(section.getList("conditions"), "trigger_zones." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseBlockInteractions(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "block_points").entrySet()) {
            YamlSection section = entry.getValue();
            definition.blockInteractions().put(entry.getKey(), new BlockInteractionDef(
                    head(section),
                    point(section.getSection("location")),
                    section.getString("click", "right"),
                    conditions(section.getList("conditions"), "block_points." + entry.getKey() + ".conditions"),
                    actions(section.getList("actions"), "block_points." + entry.getKey() + ".actions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseRewards(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "reward_points").entrySet()) {
            YamlSection section = entry.getValue();
            definition.rewards().put(entry.getKey(), new RewardDef(
                    head(section),
                    point(section.getSection("location")),
                    section.getString("loot_table", ""),
                    conditions(section.getList("conditions"), "reward_points." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseOptions(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "option_points").entrySet()) {
            YamlSection section = entry.getValue();
            List<OptionCase> cases = new ArrayList<>();
            for (Map.Entry<String, YamlSection> caseEntry : sections(section, "cases").entrySet()) {
                YamlSection caseSection = caseEntry.getValue();
                cases.add(new OptionCase(
                        caseSection.getString("label", caseEntry.getKey()),
                        caseSection.getString("case", caseEntry.getKey()),
                        caseSection.getString("ending", ""),
                        regions(caseSection.getMapList("seal_regions"))
                ));
            }
            FlowPoint safePoint = section.contains("safe-point")
                    ? point(section.getSection("safe-point"))
                    : null;
            Map<String, String> endingMap = new LinkedHashMap<>();
            YamlSection endings = section.getSection("ending_map");
            if (endings != null && !endings.isEmpty()) {
                for (String key : endings.getKeys(false)) {
                    String value = endings.getString(key, "");
                    if (!value.isBlank()) {
                        endingMap.put(key, value);
                    }
                }
            }
            definition.options().put(entry.getKey(), new OptionDef(
                    head(section),
                    section.getString("option_id", entry.getKey()),
                    point(section.getSection("location")),
                    section.getString("select_mode", "single"),
                    cases,
                    section.getInt("time_limit_seconds", 0),
                    section.getInt("min_select", 1),
                    section.getInt("max_select", 1),
                    conditions(section.getList("conditions"), "option_points." + entry.getKey() + ".conditions"),
                    safePoint,
                    endingMap,
                    triggerOf(section)
            ));
        }
    }

    private void parseHints(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "tip_points").entrySet()) {
            YamlSection section = entry.getValue();
            definition.hints().put(entry.getKey(), new HintDef(
                    head(section),
                    section.contains("location") ? point(section.getSection("location")) : null,
                    section.contains("region") ? region(section.getSection("region")) : null,
                    section.getString("text", ""),
                    tipType(section),
                    conditions(section.getList("conditions"), "tip_points." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private String tipType(YamlSection section) {
        String raw = section.getString("type", "message");
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "message", "bossbar", "actionbar", "title" -> value;
            default -> "message";
        };
    }

    private void parseTeleportZones(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "teleport_zones").entrySet()) {
            YamlSection section = entry.getValue();
            definition.teleportZones().put(entry.getKey(), new TeleportZoneDef(
                    head(section),
                    region(section.getSection("region")),
                    point(section.getSection("target")),
                    conditions(section.getList("conditions"), "teleport_zones." + entry.getKey() + ".conditions"),
                    section.getBoolean("all_members", false),
                    triggerOf(section)
            ));
        }
    }

    private void parseBoundaryZones(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "boundary_zones").entrySet()) {
            YamlSection section = entry.getValue();
            definition.boundaryZones().put(entry.getKey(), new BoundaryZoneDef(
                    head(section),
                    region(section.getSection("region")),
                    section.contains("pullback") ? point(section.getSection("pullback")) : null,
                    conditions(section.getList("conditions"), "boundary_zones." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseEffectZones(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "effect_zones").entrySet()) {
            YamlSection section = entry.getValue();
            definition.effectZones().put(entry.getKey(), new EffectZoneDef(
                    head(section),
                    region(section.getSection("region")),
                    effectSpecs(section.getList("effects")),
                    section.getInt("interval_ticks", 40),
                    conditions(section.getList("conditions"), "effect_zones." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private List<String> effectSpecs(List<?> raw) {
        List<String> effects = new ArrayList<>();
        if (raw == null) {
            return effects;
        }
        for (Object rawEffect : raw) {
            effects.add(String.valueOf(rawEffect));
        }
        return effects;
    }

    private void parseMechanisms(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "mechanism_zones").entrySet()) {
            YamlSection section = entry.getValue();
            List<BlockStateTarget> targets = new ArrayList<>();
            for (Map.Entry<String, YamlSection> targetEntry : sections(section, "targets").entrySet()) {
                targets.add(new BlockStateTarget(
                        point(targetEntry.getValue().getSection("location")),
                        targetEntry.getValue().getString("block_data", "")
                ));
            }
            definition.mechanisms().put(entry.getKey(), new MechanismDef(
                    head(section),
                    targets,
                    conditions(section.getList("conditions"), "mechanism_zones." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseRoomTimers(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "room_timer_zones").entrySet()) {
            YamlSection section = entry.getValue();
            YamlSection onZero = section.getSection("on_zero");
            String onZeroType = onZero == null ? "hint" : onZero.getString("type", "hint");
            if (onZero != null) {
                validateActionType(onZeroType, "room_timer_zones." + entry.getKey() + ".on_zero");
            }
            definition.roomTimers().put(entry.getKey(), new RoomTimerDef(
                    head(section),
                    region(section.getSection("region")),
                    section.getInt("seconds", 60),
                    onZero == null
                            ? new FlowActionDef("hint", Map.of("text", "time up"))
                            : new FlowActionDef(onZeroType, flatSection(onZero)),
                    conditions(section.getList("conditions"), "room_timer_zones." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseKillTargets(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "kill_targets").entrySet()) {
            YamlSection section = entry.getValue();
            definition.killTargets().put(entry.getKey(), new KillTargetDef(
                    head(section),
                    section.getString("target", ""),
                    section.getInt("count", 1),
                    section.contains("scope") ? region(section.getSection("scope")) : null,
                    actions(section.getList("actions"), "kill_targets." + entry.getKey() + ".actions"),
                    conditions(section.getList("conditions"), "kill_targets." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseItemInteractions(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "item_points").entrySet()) {
            YamlSection section = entry.getValue();
            definition.itemInteractions().put(entry.getKey(), new ItemInteractionDef(
                    head(section),
                    point(section.getSection("location")),
                    section.getString("item", ""),
                    section.getInt("amount", 1),
                    section.getBoolean("consume", false),
                    conditions(section.getList("conditions"), "item_points." + entry.getKey() + ".conditions"),
                    actions(section.getList("actions"), "item_points." + entry.getKey() + ".actions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseFxPoints(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "fx_points").entrySet()) {
            YamlSection section = entry.getValue();
            definition.fxPoints().put(entry.getKey(), new FxDef(
                    head(section),
                    section.contains("location") ? point(section.getSection("location")) : null,
                    section.contains("region") ? region(section.getSection("region")) : null,
                    section.getString("sound", ""),
                    section.getString("particle", ""),
                    section.getDouble("radius", 8.0D),
                    conditions(section.getList("conditions"), "fx_points." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseTempItems(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "temp_items").entrySet()) {
            YamlSection section = entry.getValue();
            definition.tempItems().put(entry.getKey(), new TempItemDef(
                    head(section),
                    section.getString("item", ""),
                    section.getInt("amount", 1),
                    section.getString("timing", "entry"),
                    section.getString("hint", ""),
                    conditions(section.getList("conditions"), "temp_items." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseDamageModifiers(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "damage_modifier_zones").entrySet()) {
            YamlSection section = entry.getValue();
            definition.damageModifiers().put(entry.getKey(), new DamageModifierDef(
                    head(section),
                    region(section.getSection("region")),
                    section.getDouble("multiplier", 1.0D),
                    section.getDouble("min", -1.0D),
                    section.getDouble("max", -1.0D),
                    conditions(section.getList("conditions"),
                            "damage_modifier_zones." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseHealZones(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "heal_zones").entrySet()) {
            YamlSection section = entry.getValue();
            definition.healZones().put(entry.getKey(), new HealZoneDef(
                    head(section),
                    region(section.getSection("region")),
                    section.getDouble("amount", 1.0D),
                    section.getInt("interval_ticks", 40),
                    conditions(section.getList("conditions"),
                            "heal_zones." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseBuffZones(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "buff_zones").entrySet()) {
            YamlSection section = entry.getValue();
            definition.buffZones().put(entry.getKey(), new BuffZoneDef(
                    head(section),
                    region(section.getSection("region")),
                    effectSpecs(section.getList("effects")),
                    section.getInt("interval_ticks", 40),
                    conditions(section.getList("conditions"),
                            "buff_zones." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseShieldZones(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "shield_zones").entrySet()) {
            YamlSection section = entry.getValue();
            definition.shieldZones().put(entry.getKey(), new ShieldZoneDef(
                    head(section),
                    region(section.getSection("region")),
                    section.getString("mob", ""),
                    section.getDouble("amount", 4.0D),
                    section.getInt("interval_ticks", 40),
                    conditions(section.getList("conditions"),
                            "shield_zones." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseMobModifiers(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "mob_modifiers").entrySet()) {
            YamlSection section = entry.getValue();
            definition.mobModifiers().put(entry.getKey(), new MobModifierDef(
                    head(section),
                    section.getString("mob", ""),
                    section.getDouble("health_multiplier", 1.0D),
                    section.getDouble("damage_multiplier", 1.0D),
                    section.getBoolean("glow", false),
                    section.getString("name_prefix", ""),
                    conditions(section.getList("conditions"),
                            "mob_modifiers." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseLootChests(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "loot_chests").entrySet()) {
            YamlSection section = entry.getValue();
            definition.lootChests().put(entry.getKey(), new LootChestDef(
                    head(section),
                    point(section.getSection("location")),
                    section.getString("loot_table", ""),
                    section.getInt("refill_seconds", 0),
                    conditions(section.getList("conditions"),
                            "loot_chests." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseCheckpointShops(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "checkpoint_shops").entrySet()) {
            YamlSection section = entry.getValue();
            definition.checkpointShops().put(entry.getKey(), new CheckpointShopDef(
                    head(section),
                    point(section.getSection("location")),
                    section.getString("currency", "tokens"),
                    section.getString("provider", ""),
                    shopItems(section.getList("items")),
                    conditions(section.getList("conditions"),
                            "checkpoint_shops." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private List<ShopItem> shopItems(List<?> raw) {
        List<ShopItem> items = new ArrayList<>();
        if (raw == null) {
            return items;
        }
        for (Object entry : raw) {
            if (!(entry instanceof Map<?, ?> map)) {
                continue;
            }
            Object rawItem = map.get("item");
            String item = rawItem == null ? "" : String.valueOf(rawItem);
            if (item.isBlank()) {
                continue;
            }
            int amount = map.get("amount") instanceof Number number ? number.intValue() : 1;
            int price = map.get("price") instanceof Number number ? number.intValue() : 0;
            items.add(new ShopItem(item, Math.max(1, amount), Math.max(0, price)));
        }
        return items;
    }

    private void parseVariableZones(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "variable_zones").entrySet()) {
            YamlSection section = entry.getValue();
            definition.variableZones().put(entry.getKey(), new VariableZoneDef(
                    head(section),
                    region(section.getSection("region")),
                    section.getString("key", ""),
                    section.getString("value", ""),
                    section.getString("leave_value", ""),
                    conditions(section.getList("conditions"),
                            "variable_zones." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseSpectatorZones(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "spectator_zones").entrySet()) {
            YamlSection section = entry.getValue();
            definition.spectatorZones().put(entry.getKey(), new SpectatorZoneDef(
                    head(section),
                    region(section.getSection("region")),
                    conditions(section.getList("conditions"),
                            "spectator_zones." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseTimeScales(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "time_scales").entrySet()) {
            YamlSection section = entry.getValue();
            definition.timeScales().put(entry.getKey(), new TimeScaleDef(
                    head(section),
                    section.getDouble("rate", 1.0D),
                    conditions(section.getList("conditions"),
                            "time_scales." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseWeatherControls(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "weather_controls").entrySet()) {
            YamlSection section = entry.getValue();
            definition.weatherControls().put(entry.getKey(), new WeatherControlDef(
                    head(section),
                    weather(section.getString("weather", "clear")),
                    section.getInt("duration", 0),
                    conditions(section.getList("conditions"),
                            "weather_controls." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private String weather(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "rain", "thunder" -> value;
            default -> "clear";
        };
    }

    private void parseMobCaps(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "mob_cap_zones").entrySet()) {
            YamlSection section = entry.getValue();
            definition.mobCaps().put(entry.getKey(), new MobCapDef(
                    head(section),
                    region(section.getSection("region")),
                    section.getInt("max", 0),
                    conditions(section.getList("conditions"),
                            "mob_cap_zones." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseKillStreaks(YamlSection root, FlowDefinition definition) {
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "kill_streaks").entrySet()) {
            YamlSection section = entry.getValue();
            definition.killStreaks().put(entry.getKey(), new KillStreakDef(
                    head(section),
                    section.getString("target", ""),
                    section.getInt("count", 3),
                    section.getInt("timeout_seconds", 0),
                    actions(section.getList("actions"), "kill_streaks." + entry.getKey() + ".actions"),
                    conditions(section.getList("conditions"),
                            "kill_streaks." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
    }

    private void parseRooms(YamlSection root, FlowDefinition definition) {
        List<RoomDef> rooms = new ArrayList<>();
        for (Map.Entry<String, YamlSection> entry : moduleSections(root, "room_zones").entrySet()) {
            YamlSection section = entry.getValue();
            rooms.add(new RoomDef(
                    entry.getKey(),
                    section.getInt("order", rooms.size() + 1),
                    region(section.getSection("region")),
                    section.contains("arrival") ? point(section.getSection("arrival")) : null,
                    conditions(section.getList("conditions"), "room_zones." + entry.getKey() + ".conditions"),
                    triggerOf(section)
            ));
        }
        rooms.sort((left, right) -> Integer.compare(left.order(), right.order()));
        definition.addRooms(rooms);
    }

    private Head head(YamlSection section) {
        YamlSection limits = section.getSection("limits");
        TriggerLimits triggerLimits = new TriggerLimits(
                limits == null ? 0 : limits.getInt("trigger", 0),
                limits == null ? 0 : limits.getInt("player", 0),
                limits == null ? 0 : limits.getInt("total", 0)
        );
        return new Head(section.getString("id", ""), section.getBoolean("enabled", true), triggerLimits);
    }

    private TriggerSpec triggerOf(YamlSection section) {
        YamlSection trigger = section.getSection("trigger");
        TriggerSpec defaults = TriggerSpec.defaults();
        if (trigger == null) {
            return defaults;
        }
        String actor = normalizeActor(trigger.getString("actor", defaults.actor()));
        String event = trigger.getString("event", defaults.event());
        int range = trigger.getInt("range", defaults.range());
        int minPlayers = trigger.getInt("min_players", defaults.minPlayers());
        boolean once = trigger.getBoolean("once", defaults.once());
        validateActorEvent(actor, event);
        return new TriggerSpec(actor, event, range, minPlayers, once);
    }

    private String normalizeActor(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "player", "team", "entity" -> value;
            default -> "player";
        };
    }

    private void validateActorEvent(String actor, String event) {
        String value = event == null ? "" : event.trim().toLowerCase(Locale.ROOT);
        boolean deathLike = value.contains("death") || value.contains("kill") || value.contains("die");
        boolean enterLike = value.contains("enter") || value.contains("click") || value.contains("interact")
                || value.contains("activate") || value.contains("open");
        if (deathLike && !"entity".equals(actor)) {
            warnings.add("trigger.event=" + event + " 与 trigger.actor=" + actor + " 不匹配, 死亡类事件主语应为 entity, 已保留配置");
        } else if (enterLike && "entity".equals(actor)) {
            warnings.add("trigger.event=" + event + " 与 trigger.actor=" + actor + " 不匹配, 进入/点击类事件主语应为 player 或 team, 已保留配置");
        }
    }

    private List<ConditionDef> conditions(List<?> raw, String source) {
        List<ConditionDef> parsed = new ArrayList<>();
        if (raw == null) {
            return parsed;
        }
        for (Object entry : raw) {
            if (entry instanceof Map<?, ?> map) {
                ConditionDef condition = parseCondition(map, source);
                if (condition != null) {
                    parsed.add(condition);
                }
            }
        }
        return parsed;
    }

    private ConditionDef parseCondition(Map<?, ?> map, String source) {
        Object rawType = map.get("type");
        String type = rawType == null ? "" : String.valueOf(rawType);
        if (type.isEmpty()) {
            return null;
        }
        Map<String, Object> params = new LinkedHashMap<>();
        List<ConditionDef> children = new ArrayList<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            String key = String.valueOf(entry.getKey());
            if ("type".equals(key) || "logic".equals(key) || "when".equals(key)) {
                continue;
            }
            if ("children".equals(key) && entry.getValue() instanceof List<?> list) {
                for (Object child : list) {
                    if (child instanceof Map<?, ?> childMap) {
                        ConditionDef parsedChild = parseCondition(childMap, source + ".children");
                        if (parsedChild != null) {
                            children.add(parsedChild);
                        }
                    }
                }
                continue;
            }
            params.put(key, entry.getValue());
        }
        validateConditionType(type, source, !children.isEmpty());
        Object rawLogic = map.get("logic");
        return new ConditionDef(type, params,
                rawLogic == null ? "AND" : String.valueOf(rawLogic), children);
    }

    private List<FlowActionDef> actions(List<?> raw, String source) {
        List<FlowActionDef> parsed = new ArrayList<>();
        if (raw == null) {
            return parsed;
        }
        for (Object entry : raw) {
            if (entry instanceof Map<?, ?> map) {
                Object rawType = map.get("type");
                String type = rawType == null ? "" : String.valueOf(rawType);
                if (!type.isEmpty()) {
                    validateActionType(type, source);
                    parsed.add(new FlowActionDef(type, flatParams(map)));
                }
            }
        }
        return parsed;
    }

    private Map<String, Object> flatSection(YamlSection section) {
        Map<String, Object> params = new LinkedHashMap<>();
        for (String key : section.getKeys(false)) {
            if (!"type".equals(key)) {
                Object value = section.get(key);
                if (value != null) {
                    params.put(key, value);
                }
            }
        }
        return params;
    }

    private Map<String, Object> flatParams(Map<?, ?> map) {
        Map<String, Object> params = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            String key = String.valueOf(entry.getKey());
            if (!"type".equals(key)) {
                params.put(key, entry.getValue());
            }
        }
        return params;
    }

    private Map<String, YamlSection> moduleSections(YamlSection root, String section) {
        return sections(root, section);
    }

    private Map<String, YamlSection> sections(YamlSection parent, String path) {
        Map<String, YamlSection> result = new LinkedHashMap<>();
        YamlSection section = parent.getSection(path);
        if (section == null) {
            return result;
        }
        for (String key : section.getKeys(false)) {
            YamlSection child = section.getSection(key);
            if (child != null) {
                result.put(key, child);
            }
        }
        return result;
    }

    private FlowPoint point(YamlSection section) {
        if (section == null) {
            throw new IllegalArgumentException("位置缺失");
        }
        double x = section.getDouble("x", 0.0D);
        double y = section.getDouble("y", 64.0D);
        double z = section.getDouble("z", 0.0D);
        checkBounds(x, y, z);
        return new FlowPoint(x, y, z,
                section.getDouble("yaw", 0.0D).floatValue(),
                section.getDouble("pitch", 0.0D).floatValue());
    }

    private FlowRegion region(YamlSection section) {
        if (section == null) {
            throw new IllegalArgumentException("区域缺失");
        }
        double minX = section.getDouble("min.x", 0.0D);
        double minY = section.getDouble("min.y", -64.0D);
        double minZ = section.getDouble("min.z", 0.0D);
        double maxX = section.getDouble("max.x", 0.0D);
        double maxY = section.getDouble("max.y", 320.0D);
        double maxZ = section.getDouble("max.z", 0.0D);
        checkBounds(minX, minY, minZ);
        checkBounds(maxX, maxY, maxZ);
        return new FlowRegion(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private List<FlowRegion> regions(List<Map<?, ?>> raw) {
        List<FlowRegion> parsed = new ArrayList<>();
        if (raw == null) {
            return parsed;
        }
        for (Map<?, ?> map : raw) {
            double minX = regionValue(map, "min", "x", 0.0D);
            double minY = regionValue(map, "min", "y", -64.0D);
            double minZ = regionValue(map, "min", "z", 0.0D);
            double maxX = regionValue(map, "max", "x", 0.0D);
            double maxY = regionValue(map, "max", "y", 320.0D);
            double maxZ = regionValue(map, "max", "z", 0.0D);
            checkBounds(minX, minY, minZ);
            checkBounds(maxX, maxY, maxZ);
            parsed.add(new FlowRegion(minX, minY, minZ, maxX, maxY, maxZ));
        }
        return parsed;
    }

    private static double regionValue(Map<?, ?> map, String corner, String axis, double fallback) {
        Object flat = map.get(corner + "." + axis);
        if (flat != null) {
            return toDouble(flat, fallback);
        }
        Object cornerValue = map.get(corner);
        if (cornerValue instanceof Map<?, ?> cornerMap) {
            return toDouble(cornerMap.get(axis), fallback);
        }
        return fallback;
    }

    private static void checkBounds(double x, double y, double z) {
        if (Math.abs(x) > COORD_LIMIT || Math.abs(z) > COORD_LIMIT || y < -64.0D || y > 320.0D) {
            throw new IllegalArgumentException("coordinate out of bounds: " + x + "," + y + "," + z);
        }
    }

    private static double toDouble(Object value, double fallback) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return value == null ? fallback : Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    public static int parseTicks(String raw) {
        if (raw == null || raw.isBlank()) {
            return 40;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        try {
            if (normalized.endsWith("t")) {
                return Integer.parseInt(normalized.substring(0, normalized.length() - 1));
            }
            if (normalized.endsWith("s")) {
                return Integer.parseInt(normalized.substring(0, normalized.length() - 1)) * 20;
            }
            return Integer.parseInt(normalized);
        } catch (NumberFormatException exception) {
            return 40;
        }
    }
}
