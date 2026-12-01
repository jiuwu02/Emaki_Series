package emaki.jiuwu.craft.team.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.team.domain.RoleDef;

public record AppConfig(
        String language,
        TeamSection team,
        TeleportSection tpa,
        TeleportSection tpahere,
        ChatSection chat,
        IntegrationSection integration,
        StorageSection storage,
        BonusSection bonus,
        MigrateSection migrate) {

    public record TeamSection(
            int maxMembers,
            int nameMinLength,
            int nameMaxLength,
            int createCooldownSeconds,
            int requestTtlSeconds,
            int applyLimit,
            boolean offlineLeave,
            String defaultJoinMode,
            RoleSection roles,
            CreateSection create) {
    }

    public record RoleSection(String leaderId, String memberId, Map<String, RoleDef> definitions) {

        public RoleDef byId(String roleId) {
            return roleId == null ? null : definitions.get(roleId);
        }

        public RoleDef leader() {
            return byId(leaderId);
        }

        public RoleDef member() {
            return byId(memberId);
        }

        public List<String> ids() {
            return List.copyOf(definitions.keySet());
        }
    }

    public record CreateSection(
            boolean feeEnabled,
            String feeProvider,
            String feeCurrency,
            double feeAmount,
            Object conditions) {
    }

    public record TeleportSection(
            boolean enabled,
            int requestTtlSeconds,
            int cooldownSeconds,
            int warmupSeconds,
            boolean allowCrossWorld,
            List<String> blockedWorlds) {
    }

    public record ChatSection(int cooldownSeconds) {
    }

    public record MythicTargeterSection(boolean includeSelf, boolean aliveOnly, int maxDistance,
            boolean fallbackSelf) {
    }

    public record IntegrationSection(boolean delegateEmakiChat, boolean dungeonBridge,
            MythicTargeterSection mythicTargeter) {
    }

    public record StorageSection(String backend, int saveThrottleSeconds) {
    }

    public record SceneSection(List<String> worlds) {
    }

    public record AttributeBonus(String attribute, double value, String source, int priority, List<String> scenes) {
    }

    public record ExpBonus(double multiplier, int capPerGain, List<String> scenes) {
    }

    public record DropBonus(double quantityMultiplier, double chanceBonus, int maxStacks,
            int maxQuantityPerStack, Map<String, Double> multipliers, boolean applyToMythic,
            boolean applyToEmakiMobs, boolean emakimobsTakeover, List<String> scenes) {
    }

    public record BonusSection(boolean enabled, Map<String, SceneSection> scenes,
            Map<String, AttributeBonus> attributes, ExpBonus exp, DropBonus drop) {
    }

    public record MigrateSection(boolean enabled) {
    }

    public static AppConfig defaults() {
        Map<String, RoleDef> roles = new LinkedHashMap<>();
        roles.put("leader", new RoleDef("leader", "\u961f\u957f", 100, Set.of("*")));
        roles.put("member", new RoleDef("member", "\u6210\u5458", 0,
                Set.of("chat", "teleport", "leave")));
        Map<String, SceneSection> scenes = new LinkedHashMap<>();
        scenes.put("wild", new SceneSection(List.of("*")));
        Map<String, Double> dropMultipliers = new LinkedHashMap<>();
        dropMultipliers.put("vanilla", 1.0D);
        dropMultipliers.put("mythic", 1.0D);
        dropMultipliers.put("emakimobs", 1.0D);
        return new AppConfig(
                "zh_CN",
                new TeamSection(4, 3, 16, 60, 30, 5, true, "apply",
                        new RoleSection("leader", "member", Map.copyOf(roles)),
                        new CreateSection(false, "vault", "default", 0.0D, List.of())),
                new TeleportSection(false, 30, 10, 3, true, List.of()),
                new TeleportSection(false, 30, 30, 3, true, List.of()),
                new ChatSection(3),
                new IntegrationSection(true, false, new MythicTargeterSection(false, true, 0, false)),
                new StorageSection("file", 5),
                new BonusSection(true, Map.copyOf(scenes), Map.of(),
                        new ExpBonus(1.0D, 0, List.of()),
                        new DropBonus(1.0D, 0.0D, 0, 0, Map.copyOf(dropMultipliers), true, true, true, List.of())),
                new MigrateSection(false));
    }

    public static AppConfig parse(YamlSection section) {
        AppConfig defaults = defaults();
        if (section == null) {
            return defaults;
        }
        TeamSection teamDefaults = defaults.team();
        TeleportSection tpaDefaults = defaults.tpa();
        TeleportSection tpahereDefaults = defaults.tpahere();
        return new AppConfig(
                section.getString("language", defaults.language()),
                new TeamSection(
                        section.getInt("team.max_members", teamDefaults.maxMembers()),
                        section.getInt("team.name.min_length", teamDefaults.nameMinLength()),
                        section.getInt("team.name.max_length", teamDefaults.nameMaxLength()),
                        section.getInt("team.create_cooldown_seconds", teamDefaults.createCooldownSeconds()),
                        section.getInt("team.request_ttl_seconds", teamDefaults.requestTtlSeconds()),
                        section.getInt("team.apply_limit", teamDefaults.applyLimit()),
                        section.getBoolean("team.offline_leave", teamDefaults.offlineLeave()),
                        section.getString("team.default_join_mode", teamDefaults.defaultJoinMode()),
                        parseRoles(section, teamDefaults.roles()),
                        new CreateSection(
                                section.getBoolean("team.create.fee.enabled", false),
                                section.getString("team.create.fee.provider", "vault"),
                                section.getString("team.create.fee.currency", "default"),
                                section.getDouble("team.create.fee.amount", 0.0D),
                                section.get("team.create.conditions"))),
                new TeleportSection(
                        section.getBoolean("teleport.tpa.enabled", tpaDefaults.enabled()),
                        section.getInt("teleport.tpa.request_ttl_seconds", tpaDefaults.requestTtlSeconds()),
                        section.getInt("teleport.tpa.cooldown_seconds", tpaDefaults.cooldownSeconds()),
                        section.getInt("teleport.tpa.warmup_seconds", tpaDefaults.warmupSeconds()),
                        section.getBoolean("teleport.tpa.allow_cross_world", tpaDefaults.allowCrossWorld()),
                        section.getStringList("teleport.tpa.blocked_worlds")),
                new TeleportSection(
                        section.getBoolean("teleport.tpahere.enabled", tpahereDefaults.enabled()),
                        section.getInt("teleport.tpahere.request_ttl_seconds", tpahereDefaults.requestTtlSeconds()),
                        section.getInt("teleport.tpahere.cooldown_seconds", tpahereDefaults.cooldownSeconds()),
                        section.getInt("teleport.tpahere.warmup_seconds", tpahereDefaults.warmupSeconds()),
                        section.getBoolean("teleport.tpahere.allow_cross_world", tpahereDefaults.allowCrossWorld()),
                        section.getStringList("teleport.tpahere.blocked_worlds")),
                new ChatSection(section.getInt("chat.cooldown_seconds", defaults.chat().cooldownSeconds())),
                new IntegrationSection(
                        section.getBoolean("integration.emakichat.delegate", defaults.integration().delegateEmakiChat()),
                        section.getBoolean("integration.dungeon_bridge", defaults.integration().dungeonBridge()),
                        new MythicTargeterSection(
                                section.getBoolean("integration.mythic_targeter.include_self", false),
                                section.getBoolean("integration.mythic_targeter.alive_only", true),
                                section.getInt("integration.mythic_targeter.max_distance", 0),
                                section.getBoolean("integration.mythic_targeter.fallback_self", false))),
                new StorageSection(
                        section.getString("storage.backend", defaults.storage().backend()),
                        section.getInt("storage.save_throttle_seconds", defaults.storage().saveThrottleSeconds())),
                parseBonus(section, defaults.bonus()),
                new MigrateSection(section.getBoolean("team.migrate.enabled", false)));
    }

    private static RoleSection parseRoles(YamlSection section, RoleSection defaults) {
        String leaderId = section.getString("team.roles.leader", defaults.leaderId());
        String memberId = section.getString("team.roles.member", defaults.memberId());
        Map<String, RoleDef> definitions = new LinkedHashMap<>();
        YamlSection defs = section.getSection("team.roles.definitions");
        if (defs != null) {
            for (String id : defs.getKeys(false)) {
                YamlSection entry = defs.getSection(id);
                if (entry == null) {
                    continue;
                }
                definitions.put(id, new RoleDef(id,
                        entry.getString("display", id),
                        entry.getInt("priority", 0),
                        Set.copyOf(entry.getStringList("actions"))));
            }
        }
        if (definitions.isEmpty()) {
            definitions.putAll(defaults.definitions());
        } else {
            definitions.putIfAbsent(leaderId, new RoleDef(leaderId, leaderId, 100, Set.of("*")));
            definitions.putIfAbsent(memberId, new RoleDef(memberId, memberId, 0,
                    Set.of("chat", "teleport", "leave")));
        }
        return new RoleSection(leaderId, memberId, Map.copyOf(definitions));
    }

    private static BonusSection parseBonus(YamlSection section, BonusSection defaults) {
        Map<String, SceneSection> scenes = new LinkedHashMap<>();
        YamlSection scenesSection = section.getSection("bonus.scenes");
        if (scenesSection != null) {
            for (String key : scenesSection.getKeys(false)) {
                YamlSection entry = scenesSection.getSection(key);
                if (entry != null) {
                    scenes.put(key, new SceneSection(entry.getStringList("worlds")));
                }
            }
        }
        if (scenes.isEmpty()) {
            scenes.putAll(defaults.scenes());
        }
        Map<String, AttributeBonus> attributes = new LinkedHashMap<>();
        YamlSection attributesSection = section.getSection("bonus.attributes");
        if (attributesSection != null) {
            for (String key : attributesSection.getKeys(false)) {
                YamlSection entry = attributesSection.getSection(key);
                if (entry == null) {
                    continue;
                }
                String attributeId = entry.getString("attribute", "");
                if (attributeId.isEmpty()) {
                    continue;
                }
                attributes.put(key, new AttributeBonus(attributeId,
                        entry.getDouble("value", 0.0D),
                        entry.getString("source", "emakiteam"),
                        entry.getInt("priority", 50),
                        entry.getStringList("scenes")));
            }
        }
        Map<String, Double> dropMultipliers = new LinkedHashMap<>(defaults.drop().multipliers());
        YamlSection multipliers = section.getSection("bonus.drop.multipliers");
        if (multipliers != null) {
            for (String key : multipliers.getKeys(false)) {
                dropMultipliers.put(key, multipliers.getDouble(key, 1.0D));
            }
        }
        return new BonusSection(
                section.getBoolean("bonus.enabled", defaults.enabled()),
                Map.copyOf(scenes),
                Map.copyOf(attributes),
                new ExpBonus(
                        section.getDouble("bonus.exp.multiplier", defaults.exp().multiplier()),
                        section.getInt("bonus.exp.cap_per_gain", defaults.exp().capPerGain()),
                        section.getStringList("bonus.exp.scenes")),
                new DropBonus(
                        section.getDouble("bonus.drop.quantity_multiplier", defaults.drop().quantityMultiplier()),
                        section.getDouble("bonus.drop.chance_bonus", defaults.drop().chanceBonus()),
                        section.getInt("bonus.drop.max_stacks", defaults.drop().maxStacks()),
                        section.getInt("bonus.drop.max_quantity_per_stack", defaults.drop().maxQuantityPerStack()),
                        Map.copyOf(dropMultipliers),
                        section.getBoolean("bonus.drop.apply_to_mythic", defaults.drop().applyToMythic()),
                        section.getBoolean("bonus.drop.apply_to_emakimobs", defaults.drop().applyToEmakiMobs()),
                        section.getBoolean("bonus.drop.emakimobs_takeover", defaults.drop().emakimobsTakeover()),
                        section.getStringList("bonus.drop.scenes")));
    }

    public static List<String> idsOf(Map<String, ?> map) {
        return new ArrayList<>(map.keySet());
    }
}
