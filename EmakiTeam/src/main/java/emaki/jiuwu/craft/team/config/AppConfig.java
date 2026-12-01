package emaki.jiuwu.craft.team.config;

import java.util.List;

import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;

public record AppConfig(
        String language,
        TeamSection team,
        TeleportSection tpa,
        TeleportSection tpahere,
        ChatSection chat,
        IntegrationSection integration,
        StorageSection storage) {

    public record TeamSection(
            int maxMembers,
            int nameMinLength,
            int nameMaxLength,
            int createCooldownSeconds,
            int requestTtlSeconds,
            int applyLimit,
            boolean offlineLeave,
            String defaultJoinMode,
            String leaderRole,
            String memberRole,
            CreateSection create) {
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

    public record IntegrationSection(boolean delegateEmakiChat) {
    }

    public record StorageSection(String backend, int saveThrottleSeconds) {
    }

    public static AppConfig defaults() {
        return new AppConfig(
                "zh_CN",
                new TeamSection(4, 3, 16, 60, 30, 5, true, "apply", "leader", "member",
                        new CreateSection(false, "vault", "default", 0.0D, List.of())),
                new TeleportSection(false, 30, 10, 3, true, List.of()),
                new TeleportSection(false, 30, 30, 3, true, List.of()),
                new ChatSection(3),
                new IntegrationSection(true),
                new StorageSection("file", 5));
    }

    public static AppConfig parse(YamlSection section) {
        AppConfig defaults = defaults();
        if (section == null) {
            return defaults;
        }
        TeamSection teamDefaults = defaults.team();
        TeleportSection tpaDefaults = defaults.tpa();
        TeleportSection tpahereDefaults = defaults.tpahere();
        List<String> tpaWorlds = section.getStringList("teleport.tpa.blocked_worlds");
        List<String> tpahereWorlds = section.getStringList("teleport.tpahere.blocked_worlds");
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
                        section.getString("team.roles.leader", teamDefaults.leaderRole()),
                        section.getString("team.roles.member", teamDefaults.memberRole()),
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
                        tpaWorlds),
                new TeleportSection(
                        section.getBoolean("teleport.tpahere.enabled", tpahereDefaults.enabled()),
                        section.getInt("teleport.tpahere.request_ttl_seconds", tpahereDefaults.requestTtlSeconds()),
                        section.getInt("teleport.tpahere.cooldown_seconds", tpahereDefaults.cooldownSeconds()),
                        section.getInt("teleport.tpahere.warmup_seconds", tpahereDefaults.warmupSeconds()),
                        section.getBoolean("teleport.tpahere.allow_cross_world", tpahereDefaults.allowCrossWorld()),
                        tpahereWorlds),
                new ChatSection(section.getInt("chat.cooldown_seconds", defaults.chat().cooldownSeconds())),
                new IntegrationSection(
                        section.getBoolean("integration.emakichat.delegate", defaults.integration().delegateEmakiChat())),
                new StorageSection(
                        section.getString("storage.backend", defaults.storage().backend()),
                        section.getInt("storage.save_throttle_seconds", defaults.storage().saveThrottleSeconds())));
    }
}
