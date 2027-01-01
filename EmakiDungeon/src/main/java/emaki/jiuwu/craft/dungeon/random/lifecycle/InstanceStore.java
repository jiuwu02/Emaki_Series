package emaki.jiuwu.craft.dungeon.random.lifecycle;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import emaki.jiuwu.craft.corelib.api.debug.FailureRecorder;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.dungeon.random.gen.Seeds;

public final class InstanceStore {

    private final File root;

    public InstanceStore(File dataFolder) {
        this.root = new File(dataFolder, "random-dungeon" + File.separator + "instances");
    }

    public File root() {
        return root;
    }

    public void save(RandomInstance instance) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("instance-world", instance.instanceId());
        map.put("dungeon-id", instance.dungeonId());
        map.put("state", instance.state().name());
        map.put("seed", instance.seed());
        Map<String, Object> sub = new LinkedHashMap<>();
        sub.put("topology", instance.seeds().topology());
        sub.put("layout", instance.seeds().layout());
        sub.put("assignment", instance.seeds().assignment());
        sub.put("orientation", instance.seeds().orientation());
        sub.put("link", instance.seeds().link());
        map.put("sub-seeds", sub);
        map.put("config-hash", instance.configHash());
        map.put("topology-hash", instance.topologyHash());
        map.put("room-count", instance.roomCount());
        map.put("generator-id", instance.generatorId());
        map.put("algorithm-version", instance.algorithmVersion());
        map.put("layout-hash", instance.layoutHash());
        map.put("template-pool-hash", instance.templatePoolHash());
        map.put("created-at", instance.createdAt());
        map.put("events", new ArrayList<>(instance.events()));
        Path target = fileOf(instance.instanceId()).toPath();
        Path temp = null;
        try {
            String content = YamlFiles.dump(map);
            if (content.isBlank()) {
                throw new IOException("无法序列化随机地牢实例: " + instance.instanceId());
            }
            Files.createDirectories(target.getParent());
            temp = Files.createTempFile(target.getParent(), "instance-", ".tmp");
            YamlFiles.saveText(temp.toFile(), content);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            temp = null;
        } catch (IOException exception) {
            FailureRecorder.recordIgnoredFailure("EmakiDungeon", "random.instance.save:" + instance.instanceId(), exception);
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException exception) {
                    FailureRecorder.recordIgnoredFailure("EmakiDungeon", "random.instance.cleanup", exception);
                }
            }
        }
    }

    private static long longValue(YamlSection section, String key, long fallback) {
        Object value = section.get(key);
        return value instanceof Number number ? number.longValue() : fallback;
    }

    public RandomInstance load(String instanceWorld) {
        File file = fileOf(instanceWorld);
        if (!file.isFile()) {
            return null;
        }
        YamlSection section = YamlFiles.load(file);
        if (section == null || section.isEmpty()) {
            return null;
        }
        YamlSection sub = section.getSection("sub-seeds");
        Seeds seeds = new Seeds(
                longValue(section, "seed", 0L),
                sub == null ? 0L : longValue(sub, "topology", 0L),
                sub == null ? 0L : longValue(sub, "layout", 0L),
                sub == null ? 0L : longValue(sub, "assignment", 0L),
                sub == null ? 0L : longValue(sub, "orientation", 0L),
                sub == null ? 0L : longValue(sub, "link", 0L));
        RandomInstance instance = new RandomInstance(
                instanceWorld,
                section.getString("dungeon-id", ""),
                longValue(section, "seed", 0L),
                seeds,
                section.getString("config-hash", ""),
                section.getString("topology-hash", ""),
                section.getInt("room-count", 0),
                section.getString("generator-id", ""),
                section.getInt("algorithm-version", 1),
                section.getString("layout-hash", ""),
                section.getString("template-pool-hash", ""));
        try {
            instance.forceState(RandomInstanceState.valueOf(
                    section.getString("state", "CREATED")));
        } catch (IllegalArgumentException ignored) {
            instance.forceState(RandomInstanceState.CREATED);
        }
        return instance;
    }

    public List<String> listRecords() {
        File[] files = root.listFiles((dir, name) -> name.endsWith(".yml"));
        List<String> names = new ArrayList<>();
        if (files != null) {
            for (File file : files) {
                names.add(file.getName().substring(0, file.getName().length() - 4));
            }
        }
        names.sort(String::compareTo);
        return names;
    }

    private File fileOf(String instanceWorld) {
        return new File(root, instanceWorld + ".yml");
    }
}
