package emaki.jiuwu.craft.team.service;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.EmakiCoreLibPlugin;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.data.SharedStateRepository;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.team.log.TeamLogTag;
import emaki.jiuwu.craft.team.api.Result;
import emaki.jiuwu.craft.team.api.TeamErrorCodes;
import emaki.jiuwu.craft.team.api.TeamJoinMode;
import emaki.jiuwu.craft.team.api.event.TeamMigrateEvent;
import emaki.jiuwu.craft.team.audit.AuditService;
import emaki.jiuwu.craft.team.config.AppConfig;
import emaki.jiuwu.craft.team.domain.TeamMember;
import emaki.jiuwu.craft.team.domain.TeamRecord;
import emaki.jiuwu.craft.team.registry.TeamRegistry;

public final class DungeonMigrateService {

    private static final String SOURCE_VERSION = "1.0.0";
    private static final String SHARED_NAMESPACE = "dungeon.party";

    private final Plugin plugin;
    private final TeamRegistry registry;
    private final Supplier<AppConfig> config;
    private final MessageService messages;
    private final Runnable saveAction;
    private final AuditService audit;

    public DungeonMigrateService(Plugin plugin, TeamRegistry registry, Supplier<AppConfig> config,
            MessageService messages, Runnable saveAction, AuditService audit) {
        this.plugin = plugin;
        this.registry = registry;
        this.config = config;
        this.messages = messages;
        this.saveAction = saveAction;
        this.audit = audit;
    }

    public record Report(int migrated, int skipped, int conflicts, int warnings, int notMigrated,
            List<String> conflictPlayers) {
    }

    public Result<Report> migrate(boolean dryRun) {
        if (!config.get().migrate().enabled()) {
            return Result.err(TeamErrorCodes.MIGRATE_DISABLED, "errors.migrate_disabled");
        }
        List<SourceParty> sources = loadFileSource();
        if (sources == null) {
            return Result.err(TeamErrorCodes.MIGRATE_VERSION_MISMATCH, "errors.migrate_version_mismatch");
        }
        boolean sharedSource = false;
        if (sources.isEmpty()) {
            List<SourceParty> shared = loadSharedSource();
            if (shared == null) {
                return Result.err(TeamErrorCodes.MIGRATE_SOURCE_MISSING, "errors.migrate_source_missing");
            }
            sources = shared;
            sharedSource = true;
        }
        List<UUID> overLimit = new ArrayList<>();
        int migrated = 0;
        int skipped = 0;
        int conflicts = 0;
        int warnings = 0;
        List<String> conflictPlayers = new ArrayList<>();
        for (SourceParty source : sources) {
            String sourceRef = "dungeon:" + source.id();
            if (findMigrated(sourceRef) != null) {
                skipped++;
                continue;
            }
            List<UUID> members = new ArrayList<>();
            for (UUID member : source.members()) {
                if (registry.teamOf(member) != null) {
                    conflicts++;
                    conflictPlayers.add(nameOf(member));
                    continue;
                }
                members.add(member);
            }
            if (members.isEmpty() || !members.contains(source.leaderId())) {
                skipped++;
                continue;
            }
            String name = deriveName(source.id());
            int maxMembers = config.get().team().maxMembers();
            if (maxMembers > 0 && members.size() > maxMembers) {
                warnings++;
                skipped++;
                overLimit.add(source.id());
                messages.warning(TeamLogTag.MIGRATE, dryRun ? "console.migrate_over_limit_dry" : "console.migrate_over_limit",
                        Map.of("team", name, "members", members.size(), "max", maxMembers));
                continue;
            }
            if (!dryRun) {
                TeamJoinMode joinMode = TeamJoinMode.fromId(config.get().team().defaultJoinMode());
                TeamRecord team = new TeamRecord(UUID.randomUUID(), name, name.toLowerCase(Locale.ROOT),
                        System.currentTimeMillis(), source.leaderId(), maxMembers,
                        joinMode == null ? TeamJoinMode.APPLY : joinMode);
                team.setSourceRef(sourceRef);
                long now = System.currentTimeMillis();
                for (UUID member : members) {
                    String role = member.equals(source.leaderId())
                            ? config.get().team().roles().leaderId()
                            : config.get().team().roles().memberId();
                    team.addMember(new TeamMember(member, nameOf(member), role, now));
                }
                team.bumpVersion();
                registry.register(team);
                audit.record(team.id(), null, "", "migrate", team.name(), sourceRef, "ok");
                callEvent(new TeamMigrateEvent(team.id(), sourceRef, false));
            } else {
                callEvent(new TeamMigrateEvent(new UUID(0L, 0L), sourceRef, true));
            }
            migrated++;
        }
        if (!dryRun && !overLimit.isEmpty()) {
            disbandInSource(overLimit, sharedSource);
        }
        Report report = new Report(migrated, skipped, conflicts, warnings, sources.size() - migrated - skipped,
                List.copyOf(conflictPlayers));
        if (!dryRun) {
            if (migrated > 0) {
                saveAction.run();
            }
            messages.warning(TeamLogTag.MIGRATE, "console.migrate_report", Map.of(
                    "migrated", report.migrated(), "skipped", report.skipped(),
                    "conflicts", report.conflicts(), "notMigrated", report.notMigrated()));
        }
        return Result.ok(report);
    }

    private TeamRecord findMigrated(String sourceRef) {
        for (TeamRecord team : registry.teams()) {
            if (sourceRef.equals(team.sourceRef())) {
                return team;
            }
        }
        return null;
    }

    private String deriveName(UUID partyId) {
        String base = "Dungeon_" + partyId.toString().replace("-", "").substring(0, 8);
        String candidate = base;
        int suffix = 2;
        while (registry.teamByName(candidate) != null) {
            candidate = base + "_" + suffix;
            suffix++;
        }
        return candidate;
    }

    private List<SourceParty> loadFileSource() {
        File file = new File(plugin.getDataFolder().getParentFile(), "EmakiDungeon" + File.separator + "parties.yml");
        if (!file.isFile()) {
            return List.of();
        }
        YamlSection root = YamlFiles.load(file);
        if (root == null || root.isEmpty()) {
            return List.of();
        }
        String version = root.getString("version", "");
        if (!SOURCE_VERSION.equals(version)) {
            return null;
        }
        YamlSection parties = root.getSection("parties");
        if (parties == null) {
            return List.of();
        }
        List<SourceParty> result = new ArrayList<>();
        for (String key : parties.getKeys(false)) {
            YamlSection entry = parties.getSection(key);
            SourceParty party = entry == null ? null : parseParty(key, entry);
            if (party != null) {
                result.add(party);
            }
        }
        return result;
    }

    private List<SourceParty> loadSharedSource() {
        SharedStateRepository shared;
        try {
            shared = EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class).getService(SharedStateRepository.class);
        } catch (RuntimeException ignored) {
            return null;
        }
        if (shared == null) {
            return null;
        }
        try {
            List<emaki.jiuwu.craft.corelib.api.data.SharedEntry> rows =
                    shared.list(SHARED_NAMESPACE).get(5, java.util.concurrent.TimeUnit.SECONDS);
            List<SourceParty> result = new ArrayList<>();
            for (emaki.jiuwu.craft.corelib.api.data.SharedEntry row : rows) {
                YamlSection entry = YamlFiles.load(row.value());
                SourceParty party = entry == null ? null : parseParty(row.key(), entry);
                if (party != null) {
                    result.add(party);
                }
            }
            return result;
        } catch (Exception ignored) {
            return null;
        }
    }

    private void disbandInSource(List<UUID> ids, boolean sharedSource) {
        if (sharedSource) {
            try {
                SharedStateRepository shared = EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class)
                        .getService(SharedStateRepository.class);
                if (shared != null) {
                    for (UUID id : ids) {
                        shared.remove(SHARED_NAMESPACE, String.valueOf(id));
                    }
                }
            } catch (RuntimeException exception) {
                messages.warning(TeamLogTag.MIGRATE, "console.migrate_disband_failed", Map.of("error", String.valueOf(exception)));
            }
            return;
        }
        File file = new File(plugin.getDataFolder().getParentFile(), "EmakiDungeon" + File.separator + "parties.yml");
        if (!file.isFile()) {
            return;
        }
        YamlSection root = YamlFiles.load(file);
        if (root == null) {
            return;
        }
        for (UUID id : ids) {
            root.set("parties." + id, null);
        }
        try {
            YamlFiles.save(file, root.asMap());
        } catch (java.io.IOException exception) {
            messages.warning(TeamLogTag.MIGRATE, "console.migrate_disband_failed", Map.of("error", String.valueOf(exception)));
        }
    }

    private SourceParty parseParty(String key, YamlSection entry) {
        try {
            String version = entry.getString("data_version", entry.getString("version", null));
            if (version != null && !SOURCE_VERSION.equals(version)) {
                return null;
            }
            UUID id = UUID.fromString(key);
            UUID leader = UUID.fromString(entry.getString("leader", ""));
            List<UUID> members = new ArrayList<>();
            for (String raw : entry.getStringList("members")) {
                members.add(UUID.fromString(raw));
            }
            if (members.isEmpty() || !members.contains(leader)) {
                return null;
            }
            return new SourceParty(id, leader, members);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private String nameOf(UUID playerId) {
        Player player = Bukkit.getPlayer(playerId);
        if (player != null) {
            return player.getName();
        }
        return String.valueOf(playerId);
    }

    private void callEvent(Event event) {
        Bukkit.getPluginManager().callEvent(event);
    }

    private record SourceParty(UUID id, UUID leaderId, List<UUID> members) {

        private SourceParty {
            members = List.copyOf(new java.util.LinkedHashSet<>(members));
        }
    }
}
