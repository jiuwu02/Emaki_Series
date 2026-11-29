package emaki.jiuwu.craft.dungeon.world;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.dungeon.config.DungeonConfig;
import java.io.IOException;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.Map;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.corelib.log.LogTag;

public final class TemplateRepository {

    private final JavaPlugin plugin;
    private final MessageService messages;
    private final File templateRoot;

    public TemplateRepository(JavaPlugin plugin, MessageService messages, File dataFolder) {
        this.plugin = plugin;
        this.messages = messages;
        this.templateRoot = new File(dataFolder, "world");
    }

    public File templateRoot() {
        return templateRoot;
    }

    public List<String> discoverDungeons() {
        File[] children = templateRoot.listFiles(File::isDirectory);
        if (children == null) {
            return List.of();
        }
        List<String> dungeons = new ArrayList<>();
        for (File child : children) {
            if (new File(child, "config.yml").isFile()) {
                dungeons.add(child.getName());
            }
        }
        return dungeons;
    }

    public Optional<File> templateDir(String dungeonId) {
        File dir = new File(templateRoot, dungeonId);
        if (dir.isDirectory() && new File(dir, "config.yml").isFile()) {
            return Optional.of(dir);
        }
        return Optional.empty();
    }

    public DungeonConfig loadConfig(String dungeonId) {
        File dir = new File(templateRoot, dungeonId);
        File configFile = new File(dir, "config.yml");
        YamlSection section = YamlFiles.load(configFile);
        if (section == null) {
            throw new IllegalArgumentException("config.yml 缺失: " + dungeonId);
        }
        return DungeonConfig.parse(section);
    }

    public @Nullable DungeonConfig findConfig(String dungeonId) {
        if (templateDir(dungeonId).isEmpty()) {
            return null;
        }
        try {
            return loadConfig(dungeonId);
        } catch (RuntimeException exception) {
            return null;
        }
    }

    public File ensureFlowFile(String dungeonId) throws IOException {
        File flowFile = new File(new File(templateRoot, dungeonId), "flow.yml");
        if (!flowFile.isFile()) {
            YamlFiles.copyResourceIfMissing(
                    plugin, "world/flow.yml", flowFile);
        }
        return flowFile;
    }

    /**
     * 为每个副本目录同步 config.yml: 不存在则从 {@code world/default_config.yml} 复制, 已存在则按
     * {@code version} 比对并补齐缺失键。
     *
     * <p>与插件级 config.yml 走同一套版本化同步: 过去这里只在文件缺失时复制, 已存在的副本配置永远
     * 拿不到新增键 (例如 multi-door / multi-doors), 必须手动删文件才能升级。
     *
     * @return 本次实际升级 (补齐了缺失键) 的副本 id
     */
    public List<String> ensureDefaultConfigs() {
        File[] children = templateRoot.listFiles(File::isDirectory);
        List<String> updated = new ArrayList<>();
        if (children == null) {
            return updated;
        }
        for (File child : children) {
            File configFile = new File(child, "config.yml");
            try {
                var synced = YamlFiles.syncVersionedResource(
                        plugin, configFile, "world/default_config.yml", "version");
                if (synced != null && synced.versionUpdated()) {
                    updated.add(child.getName());
                }
            } catch (IOException exception) {
                messages.warning(LogTag.EDITOR, "console.default_config_copy_failed", Map.of(
                        "dungeon", String.valueOf(child.getName()),
                        "error", String.valueOf(exception.getMessage())));
            }
        }
        return updated;
    }
}
