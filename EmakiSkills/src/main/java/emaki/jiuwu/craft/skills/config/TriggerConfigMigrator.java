package emaki.jiuwu.craft.skills.config;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerKind;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.log.PendingStartupLogs;

public final class TriggerConfigMigrator {

    private static final String LEGACY_ACTIVE_SECTION = "triggers";
    private static final String LEGACY_PASSIVE_SECTION = "passive_triggers";
    private static final String LEGACY_SETTINGS_SECTION = "passive_trigger_settings";
    private static final String TARGET_SECTION = "triggers";
    private static final String BACKUP_SUFFIX = ".migrated";
    private static final String HOTBAR_LEGACY_PREFIX = "hotbar_";
    private static final Pattern LEGACY_HOTBAR_DISPLAY_NAME = Pattern.compile("\\[数字键 \\d]");

    private final Plugin plugin;
    private final JavaPlugin coreLibPlugin;

    public TriggerConfigMigrator(Plugin plugin, JavaPlugin coreLibPlugin) {
        this.plugin = plugin;
        this.coreLibPlugin = coreLibPlugin;
    }

    public boolean migrate() {
        File source = new File(plugin.getDataFolder(), "config.yml");
        File target = new File(coreLibPlugin.getDataFolder(), "config.yml");
        if (!source.isFile() || !target.isFile()) {
            return false;
        }
        try {
            YamlSection runtime = YamlFiles.load(source);
            YamlSection coreLib = YamlFiles.load(target);
            YamlSection bundled = YamlFiles.loadResource(coreLibPlugin, "config.yml");
            boolean legacy = hasLegacyContent(runtime);
            int moved = legacy ? moveEntries(runtime, coreLib, bundled) : 0;
            int movedSettings = legacy ? moveSettings(runtime, coreLib, bundled) : 0;
            boolean cleaned = cleanCollapsedHotbar(coreLib);
            if (moved == 0 && movedSettings == 0 && !cleaned) {
                return false;
            }
            backup(source);
            if (moved > 0 || movedSettings > 0 || cleaned) {
                YamlFiles.save(target, coreLib);
            }
            if (legacy) {
                YamlFiles.save(source, runtime);
            }
            PendingStartupLogs.offer(plugin.getName(), LogTag.CONFIG,
                    "config.trigger_migration_done", Map.of("entries", String.valueOf(moved + movedSettings)));
            return true;
        } catch (IOException exception) {
            PendingStartupLogs.offerFailure(plugin.getName(), LogTag.CONFIG,
                    "config.trigger_migration_failed",
                    Map.of("error", String.valueOf(exception.getMessage())), exception);
            return false;
        }
    }

    private static boolean cleanCollapsedHotbar(YamlSection coreLib) {
        String hotbarId = CoreTriggerKind.HOTBAR.id();
        String path = TARGET_SECTION + "." + hotbarId + ".display_name";
        if (!coreLib.contains(path)) {
            return false;
        }
        String current = coreLib.getString(path, "");
        if (!LEGACY_HOTBAR_DISPLAY_NAME.matcher(current).matches()) {
            return false;
        }
        coreLib.set(path, null);
        return true;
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
            String legacyKey = entry.getKey();
            if (legacyKey.startsWith(HOTBAR_LEGACY_PREFIX)) {
                continue;
            }
            String id = resolveId(legacyKey);
            if (id.isBlank() || !isCustomized(id, entry.getValue(), bundled)) {
                continue;
            }
            if (coreLib.contains(TARGET_SECTION + "." + id)) {
                continue;
            }
            coreLib.set(TARGET_SECTION + "." + id, entry.getValue().asMap());
            moved++;
        }
        runtime.set(LEGACY_ACTIVE_SECTION, null);
        runtime.set(LEGACY_PASSIVE_SECTION, null);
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
        return CoreTriggerKind.byId(key) == null ? "" : key;
    }

    private static boolean isCustomized(String id, YamlSection value, YamlSection bundled) {
        if (bundled == null) {
            return true;
        }
        String bundledPath = TARGET_SECTION + "." + id;
        if (!bundled.isSection(bundledPath)) {
            return true;
        }
        return !value.asMap().equals(bundled.getSection(bundledPath).asMap());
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
        runtime.set(LEGACY_SETTINGS_SECTION, null);
        return moved;
    }

    private void backup(File source) throws IOException {
        Path backup = source.toPath().resolveSibling(source.getName() + BACKUP_SUFFIX);
        int index = 1;
        while (Files.exists(backup)) {
            backup = source.toPath().resolveSibling(source.getName() + BACKUP_SUFFIX + "-" + index);
            index++;
        }
        Files.copy(source.toPath(), backup);
    }
}
