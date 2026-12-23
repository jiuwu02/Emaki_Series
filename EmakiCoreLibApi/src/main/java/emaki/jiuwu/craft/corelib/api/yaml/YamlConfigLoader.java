package emaki.jiuwu.craft.corelib.api.yaml;

import java.io.File;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccessProvider;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.yaml.VersionedYamlFile;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.log.PendingStartupLogs;

public class YamlConfigLoader<T> {

    private final JavaPlugin plugin;
    private final String relativePath;
    private final String resourcePath;
    private final Supplier<T> defaultsSupplier;
    private final Function<YamlSection, T> parser;
    private final String loadFailureKey;
    private final String versionKey;
    private final Consumer<VersionedYamlFile> afterUpdate;
    private volatile T current;

    public YamlConfigLoader(JavaPlugin plugin,
            String relativePath,
            Supplier<T> defaultsSupplier,
            Function<YamlSection, T> parser) {
        this(plugin, relativePath, relativePath, defaultsSupplier, parser, "console.loader_config_load_error", "");
    }

    public YamlConfigLoader(JavaPlugin plugin,
            String relativePath,
            String resourcePath,
            Supplier<T> defaultsSupplier,
            Function<YamlSection, T> parser,
            String loadFailureKey) {
        this(plugin, relativePath, resourcePath, defaultsSupplier, parser, loadFailureKey, "");
    }

    public YamlConfigLoader(JavaPlugin plugin,
            String relativePath,
            String resourcePath,
            Supplier<T> defaultsSupplier,
            Function<YamlSection, T> parser,
            String loadFailureKey,
            String versionKey) {
        this(plugin, relativePath, resourcePath, defaultsSupplier, parser, loadFailureKey, versionKey, null);
    }

    public YamlConfigLoader(JavaPlugin plugin,
            String relativePath,
            String resourcePath,
            Supplier<T> defaultsSupplier,
            Function<YamlSection, T> parser,
            String loadFailureKey,
            String versionKey,
            Consumer<VersionedYamlFile> afterUpdate) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.relativePath = Texts.isBlank(relativePath) ? "config.yml" : relativePath;
        this.resourcePath = Texts.isBlank(resourcePath) ? this.relativePath : resourcePath;
        this.defaultsSupplier = defaultsSupplier == null ? () -> null : defaultsSupplier;
        this.parser = Objects.requireNonNull(parser, "parser");
        this.loadFailureKey = Texts.isBlank(loadFailureKey) ? "console.loader_config_load_error" : loadFailureKey;
        this.versionKey = Texts.isBlank(versionKey) ? "" : versionKey;
        this.afterUpdate = afterUpdate;
        this.current = this.defaultsSupplier.get();
    }

    public T load() {
        return loadResult().value();
    }

    public LoadResult<T> loadResult() {
        try {
            File file = file();
            VersionedYamlFile versionedFile = Texts.isBlank(versionKey)
                    ? YamlFiles.loadCurrentResource(plugin, file, resourcePath)
                    : YamlFiles.syncVersionedResource(plugin, file, resourcePath, versionKey, afterUpdate);
            if (versionedFile != null && versionedFile.versionUpdated()) {
                logVersionUpdate(versionedFile);
            }
            YamlSection configuration = versionedFile == null ? null : versionedFile.root();
            T candidate = configuration == null || configuration.isEmpty()
                    ? defaultsSupplier.get()
                    : parser.apply(configuration);
            current = candidate;
            return new LoadResult<>(true, candidate, "");
        } catch (Exception exception) {
            String error = String.valueOf(exception.getMessage());
            warning(loadFailureKey, Map.of(
                    "path", relativePath,
                    "error", error
            ));
            return new LoadResult<>(false, current, error);
        }
    }

    private void logVersionUpdate(VersionedYamlFile versionedFile) {
        String oldVersion = versionedFile.previousVersion().isBlank() ? "未知" : versionedFile.previousVersion();
        Map<String, Object> replacements = Map.of(
                "path", relativePath,
                "old_version", oldVersion,
                "new_version", versionedFile.updatedVersion());
        MessageAccess messages = messages();
        if (messages != null) {
            messages.info(LogTag.LOADER, "console.versioned_file_updated", replacements);
            return;
        }
        PendingStartupLogs.offer(plugin.getName(), LogTag.LOADER, "console.versioned_file_updated", replacements);
    }

    public T current() {
        return current;
    }

    public void overrideCurrent(T current) {
        this.current = current;
    }

    public File file() {
        return plugin.getDataFolder().toPath().resolve(Path.of(relativePath)).toFile();
    }

    private void warning(String key, Map<String, ?> replacements) {
        MessageAccess messages = messages();
        if (messages != null) {
            messages.warning(LogTag.LOADER, key, replacements);
        }
    }

    private MessageAccess messages() {
        if (plugin instanceof MessageAccessProvider provider) {
            return provider.messageService();
        }
        return null;
    }

    public record LoadResult<T>(boolean success, T value, String error) {

        public LoadResult {
            error = error == null ? "" : error;
        }
    }
}