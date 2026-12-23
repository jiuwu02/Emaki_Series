package emaki.jiuwu.craft.corelib.api.loader;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.corelib.api.expression.ExpressionEngine;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccessProvider;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.yaml.MapYamlSection;
import emaki.jiuwu.craft.corelib.api.yaml.VersionedYamlFile;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.log.PendingStartupLogs;

public final class LanguageLoader implements LanguageAccess {

    private final JavaPlugin plugin;
    private final String languageDirectory;
    private final String bundledDirectory;
    private final Map<String, YamlSection> languages = new LinkedHashMap<>();
    private final YamlSection bundledFallback;
    private String currentLanguage;
    private final String fallbackLanguage;

    public LanguageLoader(JavaPlugin plugin) {
        this(plugin, "lang", "lang", "zh_CN", "zh_CN");
    }

    public LanguageLoader(JavaPlugin plugin,
            String languageDirectory,
            String bundledDirectory,
            String currentLanguage,
            String fallbackLanguage) {
        this.plugin = plugin;
        this.languageDirectory = normalizeDirectory(languageDirectory, "lang");
        this.bundledDirectory = normalizeDirectory(bundledDirectory, "lang");
        this.currentLanguage = Texts.isBlank(currentLanguage) ? "zh_CN" : currentLanguage;
        this.fallbackLanguage = Texts.isBlank(fallbackLanguage) ? "zh_CN" : fallbackLanguage;
        this.bundledFallback = loadBundledFallbackLanguage();
        if (bundledFallback != null) {
            languages.put(this.fallbackLanguage, bundledFallback);
        }
    }

    public synchronized int load() {
        languages.clear();
        if (bundledFallback != null) {
            languages.put(fallbackLanguage, bundledFallback);
        }
        File directory = dataPath(languageDirectory).toFile();
        if (!directory.exists()) {
            try {
                YamlFiles.ensureDirectory(directory.toPath());
            } catch (IOException exception) {
                warning("loader.lang_directory_create_failed", Map.of("path", directory.getPath()));
            }
        }
        Set<String> loggedUpdates = new LinkedHashSet<>();
        Map<String, String> bundledResources = new HashMap<>();
        Map<String, File> targets = collectTargets(directory, bundledResources);
        for (Map.Entry<String, File> target : targets.entrySet()) {
            File file = target.getValue();
            String langId = target.getKey().replace(".yml", "").replace(".yaml", "");
            String bundledResource = bundledResources.getOrDefault(target.getKey(), bundledPath(langId));
            try {
                VersionedYamlFile versionedFile = syncVersionedLanguage(file, bundledResource, loggedUpdates);
                YamlSection loaded = versionedFile == null || versionedFile.root() == null
                        ? emptySection()
                        : versionedFile.root().copy();
                if (bundledFallback != null && fallbackLanguage.equals(langId)) {
                    YamlFiles.mergeMissingValues(loaded, bundledFallback);
                }
                languages.put(langId, loaded);
            } catch (IOException exception) {
                warning("loader.bundled_language_load_failed", Map.of("error", Texts.toStringSafe(exception.getMessage())));
                languages.put(langId, emptySection());
            }
            if (!file.exists()) {
                warning("loader.bundled_resource_missing", Map.of(
                        "type", "语言",
                        "path", file.getPath(),
                        "resource", bundledResource
                ));
            }
        }
        File fallbackFile = dataPath(languageDirectory, fallbackLanguage + ".yml").toFile();
        if (!fallbackFile.exists()) {
            warning("loader.bundled_resource_missing", Map.of(
                    "type", "语言",
                    "path", fallbackFile.getPath(),
                    "resource", bundledPath(fallbackLanguage)
            ));
        }
        return languages.size();
    }

    private Map<String, File> collectTargets(File directory, Map<String, String> bundledResources) {
        Map<String, File> targets = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        File[] files = directory.listFiles((dir, name) -> name.endsWith(".yml") || name.endsWith(".yaml"));
        if (files != null) {
            for (File file : files) {
                targets.put(file.getName(), file);
            }
        }
        for (String bundledResource : YamlFiles.listResourcePaths(plugin, bundledDirectory)) {
            String fileName = Path.of(bundledResource).getFileName().toString();
            if (Texts.isBlank(fileName)) {
                continue;
            }
            bundledResources.put(fileName, bundledResource);
            targets.putIfAbsent(fileName, dataPath(languageDirectory, fileName).toFile());
        }
        return targets;
    }

    private static YamlSection emptySection() {
        return new MapYamlSection();
    }

    private VersionedYamlFile syncVersionedLanguage(File target, String bundledResource, Set<String> loggedUpdates) throws IOException {
        VersionedYamlFile cached = YamlFiles.pollStartupCache(target);
        VersionedYamlFile versionedFile = cached != null
                ? cached
                : YamlFiles.syncVersionedResource(plugin, target, bundledResource, "version");
        logVersionUpdate(target, versionedFile, loggedUpdates);
        return versionedFile;
    }

    private void logVersionUpdate(File target, VersionedYamlFile versionedFile, Set<String> loggedUpdates) {
        if (target == null || versionedFile == null || !versionedFile.versionUpdated()) {
            return;
        }
        String key = target.getAbsolutePath();
        if (loggedUpdates != null && !loggedUpdates.add(key)) {
            return;
        }
        String path = languageDirectory + "/" + target.getName();
        String oldVersion = versionedFile.previousVersion().isBlank() ? "未知" : versionedFile.previousVersion();
        Map<String, Object> replacements = Map.of(
                "path", path,
                "old_version", oldVersion,
                "new_version", versionedFile.updatedVersion());
        MessageAccess messages = messages();
        if (messages != null) {
            messages.info(LogTag.LOADER, "console.versioned_file_updated", replacements);
            return;
        }
        PendingStartupLogs.offer(plugin.getName(), LogTag.LOADER, "console.versioned_file_updated", replacements);
    }

    public synchronized boolean setLanguage(String language) {
        if (Texts.isBlank(language) || !languages.containsKey(language)) {
            return false;
        }
        currentLanguage = language;
        return true;
    }

    public synchronized Object getValue(String key) {
        Object value = getNestedValue(currentLanguage, key);
        if (value == null && !currentLanguage.equals(fallbackLanguage)) {
            value = getNestedValue(fallbackLanguage, key);
        }
        return value;
    }

    public synchronized String getMessage(String key) {
        return getMessage(key, Map.of());
    }

    public synchronized String getMessage(String key, Map<String, ?> replacements) {
        Object value = getValue(key);
        if (value == null) {
            return key;
        }
        Map<String, ?> safeReplacements = replacements == null ? Map.of() : replacements;
        return value instanceof String text
                ? Texts.formatTemplate(text, safeReplacements)
                : ExpressionEngine.evaluateStringConfig(value, safeReplacements);
    }

    public synchronized YamlSection getSection(String key) {
        Object value = getValue(key);
        if (value instanceof Map<?, ?> map) {
            return new MapYamlSection(MapYamlSection.normalizeMap(map));
        }
        return value instanceof YamlSection section ? section : null;
    }

    public synchronized String currentLanguage() {
        return currentLanguage;
    }

    private YamlSection loadBundledFallbackLanguage() {
        VersionedYamlFile versionedFile = YamlFiles.loadVersionedResource(plugin, bundledPath(fallbackLanguage));
        return versionedFile == null || versionedFile.root() == null ? null : versionedFile.root().copy();
    }

    private Object getNestedValue(String language, String dottedPath) {
        YamlSection configuration = languages.get(language);
        if (configuration == null) {
            return null;
        }
        Object direct = configuration.get(dottedPath);
        if (direct != null) {
            return direct;
        }
        return configuration.getSection(dottedPath);
    }

    private Path dataPath(String first, String... more) {
        return plugin.getDataFolder().toPath().resolve(Path.of(first, more));
    }

    private String bundledPath(String language) {
        return bundledDirectory + "/" + language + ".yml";
    }

    private String normalizeDirectory(String value, String fallback) {
        String normalized = Texts.toStringSafe(value).trim().replace('\\', '/');
        if (normalized.isBlank()) {
            return fallback;
        }
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized.isBlank() ? fallback : normalized;
    }

    private MessageAccess messages() {
        if (plugin instanceof MessageAccessProvider provider) {
            return provider.messageService();
        }
        return null;
    }

    private void warning(String key, Map<String, ?> replacements) {
        MessageAccess messages = messages();
        if (messages != null) {
            messages.warning(LogTag.LOADER, key, replacements);
        }
    }
}
