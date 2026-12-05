package emaki.jiuwu.craft.team.chat;

import java.lang.reflect.Method;
import java.util.UUID;

import org.bukkit.entity.Player;

final class TrChatTeamChatBackend implements TeamChatBackend {

    static final String ID = "trchat";

    private static final String API_CLASS = "me.arasple.mc.trchat.api.impl.DefaultTrChatAPI";
    private static final String CHANNEL_MANAGER_CLASS = "me.arasple.mc.trchat.api.ChannelManager";
    private static final String CHANNEL_CLASS = "me.arasple.mc.trchat.module.display.channel.Channel";

    private final String channelId;

    private volatile boolean resolved;
    private Object apiInstance;
    private Method getChannelManager;
    private Method getChannel;
    private Method channelExecute;

    TrChatTeamChatBackend(String channelId) {
        this.channelId = channelId == null || channelId.isEmpty() ? "team" : channelId;
    }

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
        return false;
    }

    @Override
    public boolean send(Player sender, UUID teamId, String teamName, String plainMessage) {
        if (sender == null || plainMessage == null || plainMessage.isEmpty() || !resolve()) {
            return false;
        }
        Object channel = invoke(getChannel, invoke(getChannelManager, apiInstance), channelId);
        if (channel == null) {
            return false;
        }
        return invoke(channelExecute, channel, sender, plainMessage, false) != null;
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
                getChannel = Class.forName(CHANNEL_MANAGER_CLASS).getMethod("getChannel", String.class);
                channelExecute = Class.forName(CHANNEL_CLASS)
                        .getMethod("execute", Player.class, String.class, boolean.class);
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
