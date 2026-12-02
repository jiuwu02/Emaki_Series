package emaki.jiuwu.craft.corelib.yaml;

import java.io.File;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;

import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.text.LogMessages;
import emaki.jiuwu.craft.corelib.text.LogMessagesProvider;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.yaml.VersionedYamlFile;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.corelib.log.LogTags;

public final class YamlConfigLoader<T> {

    private final JavaPlugin plugin;
    private final String relativePath;
    private final String resourcePath;
    private final Supplier<T> defaultsSupplier;
    private final Function<YamlSection, T> parser;
    private final String loadFailureKey;
    /**
     * 版本键; 非空时加载前先做版本同步, 把内置资源的缺省键合并进运行时文件并盖版本号。
     * 留空则保持只读行为 (文件存在即原样打开), 用于没有 version 字段的文件 (如 database.yml)。
     */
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

    /**
     * 带版本同步的构造器。
     *
     * <p>{@code versionKey} 非空时, 每次加载先按版本比对合并内置缺省键并盖版本号,
     * 因此升版本后运行时文件会自动补齐新增配置项, 不再需要手工部署。
     *
     * @param versionKey 版本字段键名, 传 {@code "version"} 即启用同步; 空白表示不同步
     */
    public YamlConfigLoader(JavaPlugin plugin,
            String relativePath,
            String resourcePath,
            Supplier<T> defaultsSupplier,
            Function<YamlSection, T> parser,
            String loadFailureKey,
            String versionKey) {
        this(plugin, relativePath, resourcePath, defaultsSupplier, parser, loadFailureKey, versionKey, null);
    }

    /**
     * 带版本同步与更新钩子的构造器。
     *
     * <p>{@code afterUpdate} 在合并缺省键之后、盖版本号并保存之前执行, 供模块处理
     * 需要在版本升级时同步迁移的业务字段 (例如把旧档案名改写成新档案名)。
     */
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

    /** 版本更新时在控制台留一行记录, 便于确认配置已自动补齐。 */
    private void logVersionUpdate(VersionedYamlFile versionedFile) {
        String oldVersion = versionedFile.previousVersion().isBlank() ? "未知" : versionedFile.previousVersion();
        LogMessages messages = messages();
        if (messages != null) {
            messages.info(LogTag.LOADER, "console.versioned_file_updated", Map.of(
                    "path", relativePath,
                    "old_version", oldVersion,
                    "new_version", versionedFile.updatedVersion()
            ));
            return;
        }
        LogTags.sendRaw(plugin.getLogger(), LogTag.LOADER, Level.INFO,
                "已自动更新默认文件版本: " + relativePath + " (" + oldVersion + " -> " + versionedFile.updatedVersion() + ")");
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
        LogMessages messages = messages();
        if (messages != null) {
            messages.warning(LogTag.LOADER, key, replacements);
        }
    }

    private LogMessages messages() {
        if (plugin instanceof LogMessagesProvider provider) {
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
