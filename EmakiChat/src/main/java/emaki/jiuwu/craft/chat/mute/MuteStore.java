package emaki.jiuwu.craft.chat.mute;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import emaki.jiuwu.craft.corelib.api.data.DomainSaveResult;
import emaki.jiuwu.craft.corelib.api.data.DomainSnapshot;
import emaki.jiuwu.craft.corelib.api.data.PlayerDomainRepository;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;

/**
 * 禁言记录仓储: 内存索引 + CoreLib 数据库持久化, 数据库缺席时降级为本地 mutes.yml。
 *
 * <p>与 {@code PlayerChannelStateStore} 同范式: 按玩家粒度经 {@link PlayerDomainRepository}
 * 异步读写 (domain {@code emakichat_mutes}, 乐观锁失败重试一次); repository 缺席时全量读写
 * {@code mutes.yml}, 功能不受影响 (重启仍生效)。到期判定以记录内持久化的 {@code expiresAt}
 * 绝对时刻为准 (6.3), 内存只作索引。</p>
 */
public final class MuteStore {

    private static final String DOMAIN = "emakichat_mutes";
    private static final int SCHEMA_VERSION = 1;

    private final PlayerDomainRepository repository;
    private final File storageFile;
    private final ConcurrentMap<UUID, Map<String, MuteRecord>> records = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, Long> revisions = new ConcurrentHashMap<>();

    public MuteStore(PlayerDomainRepository repository, File dataFolder) {
        this.repository = repository;
        this.storageFile = new File(dataFolder, "mutes.yml");
    }

    /** {@return 是否为数据库持久化模式} */
    public boolean databaseBacked() {
        return repository != null;
    }

    /**
     * 启动预热: 数据库模式异步加载全部玩家禁言记录, 降级模式同步读取 mutes.yml。
     */
    public void loadAll() {
        if (repository == null) {
            readYaml();
            return;
        }
        repository.listPlayers(DOMAIN).whenComplete((players, error) -> {
            if (error != null || players == null) {
                readYaml();
                return;
            }
            for (UUID player : players) {
                repository.load(player, DOMAIN).whenComplete((snapshot, loadError) -> {
                    if (loadError != null || snapshot == null) {
                        return;
                    }
                    Map<String, MuteRecord> loaded = deserialize(player, snapshot.payload());
                    if (!loaded.isEmpty()) {
                        records.put(player, loaded);
                    }
                    revisions.put(player, snapshot.revision());
                });
            }
        });
    }

    /** 覆盖写入一条禁言 (同作用域替换)。 */
    public void put(MuteRecord record) {
        Map<String, MuteRecord> updated = new LinkedHashMap<>(recordsOf(record.playerId()));
        updated.put(record.scopeKey(), record);
        records.put(record.playerId(), updated);
        persist(record.playerId());
    }

    /** 移除一个作用域的禁言; 返回被移除的记录, 不存在返回 {@code null}。 */
    public MuteRecord remove(UUID player, String scopeKey) {
        Map<String, MuteRecord> current = recordsOf(player);
        MuteRecord removed = current.get(scopeKey);
        if (removed == null) {
            return null;
        }
        Map<String, MuteRecord> updated = new LinkedHashMap<>(current);
        updated.remove(scopeKey);
        if (updated.isEmpty()) {
            records.remove(player);
        } else {
            records.put(player, updated);
        }
        persist(player);
        return removed;
    }

    /** {@return 玩家当前禁言快照 (作用域键 -> 记录), 永不为 {@code null}} */
    public Map<String, MuteRecord> recordsOf(UUID player) {
        Map<String, MuteRecord> current = records.get(player);
        return current == null ? Map.of() : Map.copyOf(current);
    }

    /** {@return 全部禁言记录 (查询用)} */
    public List<MuteRecord> allRecords() {
        List<MuteRecord> result = new ArrayList<>();
        for (Map<String, MuteRecord> byScope : records.values()) {
            result.addAll(byScope.values());
        }
        return result;
    }

    private void persist(UUID player) {
        if (repository == null) {
            writeYaml();
            return;
        }
        long revision = revisions.getOrDefault(player, 0L);
        repository.save(player, DOMAIN, player.toString(), serialize(recordsOf(player)), SCHEMA_VERSION, revision)
                .whenComplete((result, error) -> handleSave(player, result, error, true));
    }

    private void handleSave(UUID player, DomainSaveResult result, Throwable error, boolean allowRetry) {
        if (error != null || result == null) {
            return;
        }
        if (result.outcome() == DomainSaveResult.Outcome.COMMITTED) {
            revisions.put(player, result.revision());
        } else if (result.outcome() == DomainSaveResult.Outcome.STALE && allowRetry) {
            revisions.put(player, result.revision());
            repository.save(player, DOMAIN, player.toString(), serialize(recordsOf(player)),
                    SCHEMA_VERSION, result.revision())
                    .whenComplete((retry, retryError) -> handleSave(player, retry, retryError, false));
        }
    }

    // ---- 序列化 (探针可独立验证往返) ----

    static byte[] serialize(Map<String, MuteRecord> byScope) {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(byScope.size());
            for (MuteRecord record : byScope.values()) {
                out.writeUTF(record.id());
                out.writeUTF(record.playerName());
                out.writeUTF(record.scopeType());
                out.writeUTF(record.scopeChannel());
                out.writeUTF(record.issuedBy() == null ? "" : record.issuedBy().toString());
                out.writeUTF(record.issuedByName());
                out.writeLong(record.issuedAt());
                out.writeLong(record.expiresAt());
                out.writeUTF(record.reason());
            }
            out.flush();
            return bytes.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("序列化禁言记录失败", exception);
        }
    }

    static Map<String, MuteRecord> deserialize(UUID player, byte[] payload) {
        if (payload == null || payload.length == 0) {
            return Map.of();
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload))) {
            int count = in.readInt();
            Map<String, MuteRecord> result = new LinkedHashMap<>();
            for (int index = 0; index < count; index++) {
                String id = in.readUTF();
                String playerName = in.readUTF();
                String scopeType = in.readUTF();
                String scopeChannel = in.readUTF();
                String issuedByRaw = in.readUTF();
                String issuedByName = in.readUTF();
                long issuedAt = in.readLong();
                long expiresAt = in.readLong();
                String reason = in.readUTF();
                MuteRecord record = new MuteRecord(id, player, playerName, scopeType, scopeChannel,
                        issuedByRaw.isEmpty() ? null : UUID.fromString(issuedByRaw),
                        issuedByName, issuedAt, expiresAt, reason);
                result.put(record.scopeKey(), record);
            }
            return result;
        } catch (IOException | IllegalArgumentException exception) {
            return Map.of();
        }
    }

    // ---- mutes.yml 降级持久化 ----

    /** 读取长整型字段 (YamlSection 仅提供通用 {@code get}, 数字与文本形态都接受)。 */
    private static long readLong(YamlSection section, String path, long fallback) {
        Object raw = section.get(path);
        if (raw instanceof Number number) {
            return number.longValue();
        }
        if (raw instanceof String text) {
            try {
                return Long.parseLong(text.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private void readYaml() {
        if (!storageFile.isFile()) {
            return;
        }
        YamlSection root = YamlFiles.load(storageFile);
        YamlSection mutesSection = root.getSection("mutes");
        if (mutesSection == null) {
            return;
        }
        for (String playerKey : mutesSection.getKeys(false)) {
            UUID player;
            try {
                player = UUID.fromString(playerKey);
            } catch (IllegalArgumentException exception) {
                continue;
            }
            YamlSection playerSection = mutesSection.getSection(playerKey);
            if (playerSection == null) {
                continue;
            }
            Map<String, MuteRecord> loaded = new LinkedHashMap<>();
            for (String indexKey : playerSection.getKeys(false)) {
                YamlSection entry = playerSection.getSection(indexKey);
                if (entry == null) {
                    continue;
                }
                String issuedByRaw = entry.getString("issued_by", "");
                MuteRecord record = new MuteRecord(
                        entry.getString("id", UUID.randomUUID().toString()),
                        player,
                        entry.getString("player_name", player.toString()),
                        entry.getString("scope_type", "global"),
                        entry.getString("scope_channel", ""),
                        issuedByRaw == null || issuedByRaw.isEmpty() ? null : UUID.fromString(issuedByRaw),
                        entry.getString("issued_by_name", "system"),
                        readLong(entry, "issued_at", 0L),
                        readLong(entry, "expires_at", 0L),
                        entry.getString("reason", ""));
                loaded.put(record.scopeKey(), record);
            }
            if (!loaded.isEmpty()) {
                records.put(player, loaded);
            }
        }
    }

    private void writeYaml() {
        Map<String, Object> mutesYaml = new LinkedHashMap<>();
        for (Map.Entry<UUID, Map<String, MuteRecord>> playerEntry : records.entrySet()) {
            Map<String, Object> playerYaml = new LinkedHashMap<>();
            int index = 0;
            for (MuteRecord record : playerEntry.getValue().values()) {
                Map<String, Object> node = new LinkedHashMap<>();
                node.put("id", record.id());
                node.put("player_name", record.playerName());
                node.put("scope_type", record.scopeType());
                node.put("scope_channel", record.scopeChannel());
                node.put("issued_by", record.issuedBy() == null ? "" : record.issuedBy().toString());
                node.put("issued_by_name", record.issuedByName());
                node.put("issued_at", record.issuedAt());
                node.put("expires_at", record.expiresAt());
                node.put("reason", record.reason());
                playerYaml.put(String.valueOf(index++), node);
            }
            mutesYaml.put(playerEntry.getKey().toString(), playerYaml);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("mutes", mutesYaml);
        try {
            YamlFiles.save(storageFile, root);
        } catch (Exception exception) {
            throw new IllegalStateException("写入禁言记录失败: " + storageFile, exception);
        }
    }
}
