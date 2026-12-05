package emaki.jiuwu.craft.dungeon.chat;

import java.lang.reflect.Method;
import java.util.UUID;

import org.bukkit.entity.Player;

final class TrChatBackend implements ChatBackend {

    static final String ID = "trchat";

    private static final String API_CLASS = "me.arasple.mc.trchat.api.impl.DefaultTrChatAPI";
    private static final String CHANNEL_MANAGER_CLASS = "me.arasple.mc.trchat.api.ChannelManager";
    private static final String CHANNEL_CLASS = "me.arasple.mc.trchat.module.display.channel.Channel";

    private static final String GAP_JOIN_SESSION = "join_session";
    private static final String GAP_LEAVE_SESSION = "leave_session";

    private volatile boolean resolved;
    private Object apiInstance;
    private Method getChannelManager;
    private Method getChannel;
    private Method channelExecute;
    private Method channelGetId;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean available() {
        return resolve();
    }

    @Override
    public boolean capabilityGap(String capability) {
        return GAP_JOIN_SESSION.equals(capability) || GAP_LEAVE_SESSION.equals(capability);
    }

    @Override
    public String sessionIdOf(UUID playerId) {
        return "";
    }

    @Override
    public boolean joinSession(Player player, String sessionId) {
        return false;
    }

    @Override
    public boolean leaveSession(Player player, String sessionId) {
        return false;
    }

    @Override
    public boolean sendToSession(Player player, String sessionId, String plainMessage) {
        if (player == null || sessionId == null || sessionId.isEmpty() || !resolve()) {
            return false;
        }
        Object channel = invoke(getChannel, invoke(getChannelManager, apiInstance), sessionId);
        if (channel == null) {
            return false;
        }
        Object result = invoke(channelExecute, channel, player, plainMessage, false);
        return result != null;
    }

    @Override
    public void close() {
    }

    private boolean resolve() {
        if (resolved) {
            return apiInstance != null;
        }
        synchronized (this) {
            if (resolved) {
                return apiInstance != null;
            }
            try {
                Class<?> apiClass = Class.forName(API_CLASS);
                apiInstance = apiClass.getField("INSTANCE").get(null);
                getChannelManager = apiClass.getMethod("getChannelManager");
                Class<?> managerClass = Class.forName(CHANNEL_MANAGER_CLASS);
                getChannel = managerClass.getMethod("getChannel", String.class);
                Class<?> channelClass = Class.forName(CHANNEL_CLASS);
                channelExecute = channelClass.getMethod("execute", Player.class, String.class, boolean.class);
                channelGetId = channelClass.getMethod("getId");
            } catch (ReflectiveOperationException | RuntimeException exception) {
                apiInstance = null;
            }
            resolved = true;
            return apiInstance != null;
        }
    }

    private static Object invoke(Method method, Object target, Object... args) {
        if (method == null || target == null) {
            return null;
        }
        try {
            return method.invoke(target, args);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return null;
        }
    }
}
