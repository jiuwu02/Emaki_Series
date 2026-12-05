package emaki.jiuwu.craft.chat.msg;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.UnaryOperator;

import emaki.jiuwu.craft.corelib.api.data.DomainSaveResult;
import emaki.jiuwu.craft.corelib.api.data.DomainSnapshot;
import emaki.jiuwu.craft.corelib.api.data.PlayerDomainRepository;

public final class PlayerMsgStateStore {

    private static final String DOMAIN = "emakichat_msg";
    private static final int SCHEMA_VERSION = 1;

    private final PlayerDomainRepository repository;
    private final ConcurrentMap<UUID, PlayerMsgState> states = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, Long> revisions = new ConcurrentHashMap<>();

    public PlayerMsgStateStore(PlayerDomainRepository repository) {
        this.repository = repository;
    }

    public PlayerMsgState get(UUID player) {
        return states.computeIfAbsent(player, id -> new PlayerMsgState(id, null, Set.of(), true));
    }

    public void load(UUID player) {
        if (repository == null) {
            states.putIfAbsent(player, new PlayerMsgState(player, null, Set.of(), true));
            return;
        }
        repository.load(player, DOMAIN).whenComplete((snapshot, error) -> {
            if (error != null || snapshot == null) {
                states.putIfAbsent(player, new PlayerMsgState(player, null, Set.of(), true));
                revisions.putIfAbsent(player, 0L);
                return;
            }
            PlayerMsgState loaded = deserialize(player, snapshot.payload());
            states.put(player, loaded != null ? loaded : new PlayerMsgState(player, null, Set.of(), true));
            revisions.put(player, snapshot.revision());
        });
    }

    public void update(UUID player, String playerName, UnaryOperator<PlayerMsgState> updater) {
        PlayerMsgState[] applied = new PlayerMsgState[1];
        states.compute(player, (id, current) -> {
            PlayerMsgState base = current != null ? current : new PlayerMsgState(id, null, Set.of(), true);
            applied[0] = updater.apply(base);
            return applied[0];
        });
        persist(player, playerName, applied[0]);
    }

    private void persist(UUID player, String playerName, PlayerMsgState state) {
        if (repository == null) {
            return;
        }
        long revision = revisions.getOrDefault(player, 0L);
        repository.save(player, DOMAIN, playerName, serialize(state), SCHEMA_VERSION, revision)
                .whenComplete((result, error) -> handleSave(player, playerName, state, result, error, true));
    }

    private void handleSave(UUID player, String playerName, PlayerMsgState state,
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

    static byte[] serialize(PlayerMsgState state) {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeBoolean(state.lastReply() != null);
            if (state.lastReply() != null) {
                out.writeUTF(state.lastReply().toString());
            }
            out.writeInt(state.ignored().size());
            for (UUID ignored : state.ignored()) {
                out.writeUTF(ignored.toString());
            }
            out.writeBoolean(state.receiveEnabled());
            out.flush();
            return bytes.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("序列化私聊状态失败", exception);
        }
    }

    static PlayerMsgState deserialize(UUID player, byte[] payload) {
        if (payload == null || payload.length == 0) {
            return null;
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload))) {
            UUID lastReply = in.readBoolean() ? UUID.fromString(in.readUTF()) : null;
            int count = in.readInt();
            Set<UUID> ignored = new HashSet<>();
            for (int index = 0; index < count; index++) {
                ignored.add(UUID.fromString(in.readUTF()));
            }
            boolean receiveEnabled = in.readBoolean();
            return new PlayerMsgState(player, lastReply, ignored, receiveEnabled);
        } catch (IOException | IllegalArgumentException exception) {
            return null;
        }
    }
}
