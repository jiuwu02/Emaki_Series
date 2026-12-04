package emaki.jiuwu.craft.chat.state;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.UnaryOperator;

import emaki.jiuwu.craft.corelib.api.data.DomainSaveResult;
import emaki.jiuwu.craft.corelib.api.data.DomainSnapshot;
import emaki.jiuwu.craft.corelib.api.data.PlayerDomainRepository;

/**
 * 玩家频道状态仓储：内存快照 + CoreLib 数据库持久化。
 *
 * <p>读写都按玩家粒度走 {@link ConcurrentHashMap}（无锁读、整体替换），持久化经
 * {@link PlayerDomainRepository} 的异步接口；乐观锁失败时以观测到的 revision 重试一次。
 * 数据库不可用（repository 为 {@code null}）时降级为纯内存，插件功能不受影响（仅重启后不保持）。</p>
 */
public final class PlayerChannelStateStore {

    private static final String DOMAIN = "emakichat_channel";
    private static final int SCHEMA_VERSION = 1;

    private final PlayerDomainRepository repository;
    private final String defaultChannel;
    private final ConcurrentMap<UUID, PlayerChannelState> states = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, Long> revisions = new ConcurrentHashMap<>();

    public PlayerChannelStateStore(PlayerDomainRepository repository, String defaultChannel) {
        this.repository = repository;
        this.defaultChannel = defaultChannel;
    }

    /** 读取玩家当前状态；无缓存时返回默认（当前频道=默认频道、无隐藏）。 */
    public PlayerChannelState get(UUID player) {
        return states.computeIfAbsent(player, id -> new PlayerChannelState(id, defaultChannel, Set.of()));
    }

    /** 异步加载玩家状态并缓存；数据库不可用或无记录时落默认。 */
    public void load(UUID player, String playerName) {
        if (repository == null) {
            states.putIfAbsent(player, new PlayerChannelState(player, defaultChannel, Set.of()));
            return;
        }
        repository.load(player, DOMAIN).whenComplete((snapshot, error) -> {
            if (error != null || snapshot == null) {
                states.putIfAbsent(player, new PlayerChannelState(player, defaultChannel, Set.of()));
                revisions.putIfAbsent(player, 0L);
                return;
            }
            PlayerChannelState loaded = deserialize(player, snapshot.payload());
            states.put(player, loaded != null ? loaded : new PlayerChannelState(player, defaultChannel, Set.of()));
            revisions.put(player, snapshot.revision());
        });
    }

    /** 切换当前频道（FR-09 重启后保持）。 */
    public void setCurrentChannel(UUID player, String playerName, String channel) {
        mutate(player, playerName, state -> state.withCurrentChannel(channel));
    }

    /** 翻转频道接收开关（FR-12 重启后保持）。 */
    public void toggleHidden(UUID player, String playerName, String channel) {
        mutate(player, playerName, state -> state.withHiddenToggled(channel));
    }

    private void mutate(UUID player, String playerName, UnaryOperator<PlayerChannelState> updater) {
        PlayerChannelState[] applied = new PlayerChannelState[1];
        states.compute(player, (id, current) -> {
            PlayerChannelState base = current != null ? current : new PlayerChannelState(id, defaultChannel, Set.of());
            applied[0] = updater.apply(base);
            return applied[0];
        });
        persist(player, playerName, applied[0]);
    }

    private void persist(UUID player, String playerName, PlayerChannelState state) {
        if (repository == null) {
            return;
        }
        long revision = revisions.getOrDefault(player, 0L);
        repository.save(player, DOMAIN, playerName, serialize(state), SCHEMA_VERSION, revision)
                .whenComplete((result, error) -> handleSave(player, playerName, state, result, error, true));
    }

    private void handleSave(UUID player, String playerName, PlayerChannelState state,
            DomainSaveResult result, Throwable error, boolean allowRetry) {
        if (error != null || result == null) {
            return;
        }
        if (result.outcome() == DomainSaveResult.Outcome.COMMITTED) {
            revisions.put(player, result.revision());
        } else if (result.outcome() == DomainSaveResult.Outcome.STALE && allowRetry) {
            revisions.put(player, result.revision());
            repository.save(player, DOMAIN, playerName, serialize(state), SCHEMA_VERSION, result.revision())
                    .whenComplete((retry, retryError) -> handleSave(player, playerName, state, retry, retryError, false));
        }
    }

    static byte[] serialize(PlayerChannelState state) {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeUTF(state.currentChannel() == null ? "" : state.currentChannel());
            out.writeInt(state.hiddenChannels().size());
            for (String channel : state.hiddenChannels()) {
                out.writeUTF(channel);
            }
            out.flush();
            return bytes.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("序列化玩家频道状态失败", exception);
        }
    }

    static PlayerChannelState deserialize(UUID player, byte[] payload) {
        if (payload == null || payload.length == 0) {
            return null;
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload))) {
            String current = in.readUTF();
            int count = in.readInt();
            java.util.HashSet<String> hidden = new java.util.HashSet<>();
            for (int index = 0; index < count; index++) {
                hidden.add(in.readUTF());
            }
            return new PlayerChannelState(player, current.isEmpty() ? null : current, hidden);
        } catch (IOException exception) {
            return null;
        }
    }
}
