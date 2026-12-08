package emaki.jiuwu.craft.skills.config;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerKind;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.corelib.log.LogTags;

public final class TriggerConfigMigrator {

    private static final String LEGACY_ACTIVE_SECTION = "triggers";
    private static final String LEGACY_PASSIVE_SECTION = "passive_triggers";
    private static final String LEGACY_SETTINGS_SECTION = "passive_trigger_settings";
    private static final String TARGET_SECTION = "triggers";
    private static final String BACKUP_SUFFIX = ".migrated";
    private static final String HOTBAR_LEGACY_PREFIX = "hotbar_";

    private final Plugin plugin;
    private final JavaPlugin coreLibPlugin;

    public TriggerConfigMigrator(Plugin plugin, JavaPlugin coreLibPlugin) {
        this.plugin = plugin;
        this.coreLibPlugin = coreLibPlugin;
    }

    public boolean migrate() {
        File source = new File(plugin.getDataFolder(), "config.yml");
        if (!source.isFile()) {
            return false;
        }
        File target = new File(coreLibPlugin.getDataFolder(), "config.yml");
        if (!target.isFile()) {
            return false;
        }
        try {
            YamlSection runtime = YamlFiles.load(source);
            if (!hasLegacyContent(runtime)) {
                return false;
            }
            YamlSection coreLib = YamlFiles.load(target);
            YamlSection bundled = YamlFiles.loadResource(coreLibPlugin, "config.yml");
            int moved = moveEntries(runtime, coreLib, bundled);
            int movedSettings = moveSettings(runtime, coreLib, bundled);
            if (moved == 0 && movedSettings == 0) {
                return false;
            }
            backup(source);
            YamlFiles.save(target, coreLib);
            YamlFiles.save(source, runtime);
            LogTags.send(plugin, LogTag.CONFIG, Level.INFO, "config.trigger_migration_done",
                    Map.of("entries", String.valueOf(moved + movedSettings)));
            return true;
        } catch (IOException exception) {
            LogTags.send(plugin, LogTag.CONFIG, Level.WARNING, "config.trigger_migration_failed",
                    Map.of("error", String.valueOf(exception.getMessage())), exception);
            return false;
        }
    }

    private static boolean hasLegacyContent(YamlSection runtime) {
        return runtime.isSection(LEGACY_ACTIVE_SECTION)
                || runtime.isSection(LEGACY_PASSIVE_SECTION)
                || runtime.isSection(LEGACY_SETTINGS_SECTION);
    }

    private int moveEntries(YamlSection runtime, YamlSection coreLib, YamlSection bundled) {
        Map<String, YamlSection> collected = new LinkedHashMap<>();
        collect(runtime.getSection(LEGACY_ACTIVE_SECTION), collected);
        collect(runtime.getSection(LEGACY_PASSIVE_SECTION), collected);
        int moved = 0;
        for (Map.Entry<String, YamlSection> entry : collected.entrySet()) {
            String id = resolveId(entry.getKey());
            if (id.isBlank() || !isCustomized(entry.getKey(), id, entry.getValue(), bundled)) {
                continue;
            }
            if (coreLib.contains(TARGET_SECTION + "." + id)) {
                continue;
            }
            coreLib.set(TARGET_SECTION + "." + id, entry.getValue().asMap());
            moved++;
        }
        if (moved > 0) {
            runtime.set(LEGACY_ACTIVE_SECTION, null);
            runtime.set(LEGACY_PASSIVE_SECTION, null);
        }
        return moved;
    }

    private static void collect(YamlSection section, Map<String, YamlSection> target) {
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            YamlSection entry = section.getSection(key);
            if (entry != null) {
                target.putIfAbsent(key, entry);
            }
        }
    }

    private static String resolveId(String key) {
        if (key.startsWith(HOTBAR_LEGACY_PREFIX)) {
            return CoreTriggerKind.HOTBAR.id();
        }
        return CoreTriggerKind.byId(key) == null ? "" : key;
    }

    private static boolean isCustomized(String legacyKey, String id, YamlSection value, YamlSection bundled) {
        if (bundled == null) {
            return true;
        }
        String bundledPath = TARGET_SECTION + "." + id;
        if (!bundled.isSection(bundledPath)) {
            return true;
        }
        Map<String, Object> bundledValues = bundled.getSection(bundledPath).asMap();
        Map<String, Object> runtimeValues = value.asMap();
        if (legacyKey.equals(id)) {
            return !runtimeValues.equals(bundledValues);
        }
        Map<String, Object> collapsed = new LinkedHashMap<>(bundledValues);
        collapsed.putAll(runtimeValues);
        return !collapsed.equals(bundledValues);
    }

    private int moveSettings(YamlSection runtime, YamlSection coreLib, YamlSection bundled) {
        YamlSection settings = runtime.getSection(LEGACY_SETTINGS_SECTION);
        if (settings == null) {
            return 0;
        }
        int moved = 0;
        for (String key : List.of("timer_interval_ticks", "combo_timeout_ticks")) {
            if (!settings.contains(key) || coreLib.contains(TARGET_SECTION + "." + key)) {
                continue;
            }
            if (bundled != null && bundled.isSection(TARGET_SECTION)
                    && bundled.getSection(TARGET_SECTION).contains(key)
                    && String.valueOf(settings.get(key)).equals(String.valueOf(
                            bundled.getSection(TARGET_SECTION).get(key)))) {
                continue;
            }
            coreLib.set(TARGET_SECTION + "." + key, settings.get(key));
            moved++;
        }
        if (moved > 0) {
            runtime.set(LEGACY_SETTINGS_SECTION, null);
        }
        return moved;
    }

    private void backup(File source) throws IOException {
        Path backup = source.toPath().resolveSibling(source.getName() + BACKUP_SUFFIX);
        Files.copy(source.toPath(), backup, StandardCopyOption.REPLACE_EXISTING);
    }
}
