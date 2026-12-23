package emaki.jiuwu.craft.codex.action;

import java.util.concurrent.atomic.AtomicReference;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.codex.EmakiCodexPlugin;
import emaki.jiuwu.craft.corelib.api.action.CoreActionExecutionTarget;
import emaki.jiuwu.craft.corelib.api.action.CoreActionFailureKind;
import emaki.jiuwu.craft.corelib.api.action.CoreActionOutcome;
import emaki.jiuwu.craft.corelib.api.action.CoreActionStage;
import emaki.jiuwu.craft.corelib.api.action.CoreActionSubject;
import emaki.jiuwu.craft.corelib.api.action.CoreResolvedArguments;
import emaki.jiuwu.craft.corelib.api.action.CoreStageContext;
import emaki.jiuwu.craft.corelib.api.action.CoreStageParameter;
import emaki.jiuwu.craft.corelib.api.action.CoreStageParameterType;
import emaki.jiuwu.craft.corelib.api.action.CoreStagePlanningContext;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetRequirement;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceRef;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceAccess;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceUtil;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.debug.FailureRecorder;

public final class ShowAchievementToastStage implements CoreActionStage {

    private static final String PACKET_BRIDGE_CLASS =
            "emaki.jiuwu.craft.codex.advancement.packet.AchievementToastPacketBridge";
    private static final String DEFAULT_ICON = "minecraft-book";
    private static final String DEFAULT_FRAME = "task";
    private static final String DEFAULT_REMOVE_DELAY = "20t";
    private static final long DEFAULT_REMOVE_DELAY_TICKS = 20L;

    private static final ConcurrentMap<String, UUID> REMOVAL_TOKENS = new ConcurrentHashMap<>();
    private static final ConcurrentMap<String, Method> BRIDGE_METHODS = new ConcurrentHashMap<>();
    private static final AtomicReference<Class<?>> bridgeClass = new AtomicReference<>();
    private static final AtomicReference<Boolean> packetEventsPresent = new AtomicReference<>();

    private final EmakiCodexPlugin plugin;
    private final ItemSourceAccess itemSourceService;

    public ShowAchievementToastStage(@NotNull EmakiCodexPlugin plugin, ItemSourceAccess itemSourceService) {
        this.plugin = plugin;
        this.itemSourceService = itemSourceService;
    }

    @Override
    public @NotNull String id() {
        return "codex_show_toast";
    }

    @Override
    public @NotNull String description() {
        return "向目标显示一个客户端成就弹窗.";
    }

    @Override
    public @NotNull String category() {
        return "codex";
    }

    @Override
    public @NotNull List<CoreStageParameter> parameters() {
        return List.of(
                CoreStageParameter.required("title", CoreStageParameterType.STRING, "弹窗标题"),
                CoreStageParameter.optional("description", CoreStageParameterType.STRING, "",
                        "弹窗描述"),
                CoreStageParameter.optional("icon", CoreStageParameterType.STRING, DEFAULT_ICON,
                        "弹窗图标物品来源"),
                CoreStageParameter.optional("frame", CoreStageParameterType.STRING, DEFAULT_FRAME,
                        "弹窗边框: task, goal 或 challenge"),
                CoreStageParameter.optional("id", CoreStageParameterType.STRING, "",
                        "客户端弹窗 id"),
                CoreStageParameter.optional("remove_delay", CoreStageParameterType.DURATION,
                        DEFAULT_REMOVE_DELAY, "撤回弹窗前的延迟"));
    }

    @Override
    public @NotNull CoreTargetRequirement targetRequirement() {
        return CoreTargetRequirement.REQUIRED_ENTITY;
    }

    @Override
    public @NotNull CoreActionExecutionTarget executionTarget(@NotNull CoreStagePlanningContext context) {
        return CoreActionExecutionTarget.contextEntity();
    }

    @Override
    public @NotNull CoreActionOutcome execute(@NotNull CoreStageContext context,
            @NotNull CoreResolvedArguments arguments) {
        Player target = player(context.currentTarget());
        if (target == null) {
            return CoreActionOutcome.skipped("action.stage.common.not_player");
        }
        if (!isPacketEventsPresent()) {
            return CoreActionOutcome.failure(CoreActionFailureKind.MISSING_CONTEXT,
                    "action.stage.codex.toast_requires_packetevents");
        }
        String title = Texts.trim(arguments.getString("title"));
        if (title.isEmpty()) {
            return CoreActionOutcome.failure(CoreActionFailureKind.INVALID_CONFIG,
                    "action.stage.codex.title_required");
        }
        String frame = frame(arguments);
        if (frame == null) {
            return CoreActionOutcome.failure(CoreActionFailureKind.INVALID_CONFIG,
                    "action.stage.codex.unknown_frame",
                    Map.of("frame", arguments.getString("frame")));
        }
        String key = "emakicodex:toast/" + toastId(arguments);
        ItemStack icon = resolveIcon(arguments.getString("icon"));
        try {
            if (!invokeBridge("send", target, key, title, arguments.getString("description"), icon, frame)) {
                return CoreActionOutcome.failure(CoreActionFailureKind.INTERNAL_ERROR,
                        "action.stage.codex.toast_send_failed");
            }
            scheduleRemoval(target, key, removeDelayTicks(arguments));
            return CoreActionOutcome.success(Map.of("advancement", key, "frame", frame));
        } catch (Throwable throwable) {
            return CoreActionOutcome.failure(CoreActionFailureKind.INTERNAL_ERROR,
                    "action.stage.codex.toast_error",
                    Map.of("error", String.valueOf(rootMessage(throwable))));
        }
    }

    private String frame(CoreResolvedArguments arguments) {
        String frame = Texts.lower(arguments.getString("frame", DEFAULT_FRAME));
        return switch (frame) {
            case "task", "goal", "challenge" -> frame;
            default -> null;
        };
    }

    private long removeDelayTicks(CoreResolvedArguments arguments) {
        long parsed = arguments.getDurationTicks("remove_delay", DEFAULT_REMOVE_DELAY_TICKS);
        return parsed <= 0L ? DEFAULT_REMOVE_DELAY_TICKS : parsed;
    }

    private String toastId(CoreResolvedArguments arguments) {
        String raw = arguments.getString("id", "");
        String normalized = Texts.isBlank(raw) ? UUID.randomUUID().toString() : Texts.normalizeId(raw);
        StringBuilder result = new StringBuilder(normalized.length());
        for (int index = 0; index < normalized.length(); index++) {
            char ch = Character.toLowerCase(normalized.charAt(index));
            boolean safe = (ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')
                    || ch == '_' || ch == '-' || ch == '/';
            result.append(safe ? ch : '_');
        }
        return result.isEmpty() ? UUID.randomUUID().toString() : result.toString();
    }

    private ItemStack resolveIcon(String rawIcon) {
        if (itemSourceService != null) {
            try {
                ItemSourceRef source = ItemSourceUtil.parse(rawIcon);
                if (source != null) {
                    ItemStack itemStack = itemSourceService.createItem(source, 1);
                    if (itemStack != null && !itemStack.getType().isAir()) {
                        return itemStack;
                    }
                }
            } catch (RuntimeException ignored) {
                FailureRecorder.recordIgnoredFailure("EmakiCodex", "ShowAchievementToastStage.java#1", ignored);
            }
        }
        String normalized = Texts.toStringSafe(rawIcon)
                .replace("minecraft:", "")
                .replace('-', '_')
                .toUpperCase(Locale.ROOT);
        Material material = Material.matchMaterial(normalized);
        return new ItemStack(material == null ? Material.BOOK : material);
    }

    private boolean isPacketEventsPresent() {
        Boolean cached = packetEventsPresent.get();
        if (cached != null) {
            return cached;
        }
        boolean present;
        try {
            Class.forName("com.github.retrooper.packetevents.PacketEvents");
            present = true;
        } catch (ClassNotFoundException exception) {
            present = false;
        }
        packetEventsPresent.set(present);
        return present;
    }

    private boolean invokeBridge(String methodName,
            Player target,
            String key,
            String title,
            String description,
            ItemStack icon,
            String frame) throws Throwable {
        Method method = bridgeMethod(methodName);
        try {
            return Boolean.TRUE.equals(method.invoke(null, target, key, title, description, icon, frame));
        } catch (InvocationTargetException exception) {
            throw exception.getCause() == null ? exception : exception.getCause();
        }
    }

    private Method bridgeMethod(String methodName) throws ClassNotFoundException, NoSuchMethodException {
        Method cached = BRIDGE_METHODS.get(methodName);
        if (cached != null) {
            return cached;
        }
        Class<?> bridge = bridgeClass.get();
        if (bridge == null) {
            bridge = Class.forName(PACKET_BRIDGE_CLASS);
            bridgeClass.set(bridge);
        }
        Method method = bridge.getMethod(methodName, Player.class, String.class, String.class,
                String.class, ItemStack.class, String.class);
        BRIDGE_METHODS.putIfAbsent(methodName, method);
        return method;
    }

    private void scheduleRemoval(Player target, String key, long removeDelayTicks) {
        String tokenKey = target.getUniqueId() + "|" + key;
        UUID token = UUID.randomUUID();
        REMOVAL_TOKENS.put(tokenKey, token);
        if (!plugin.isEnabled()) {

            removeToast(target, key, tokenKey, token);
            return;
        }
        try {
            TaskToken scheduled = plugin.scheduling().runEntityLater(plugin, target,
                    () -> removeToast(target, key, tokenKey, token),
                    () -> { },
                    removeDelayTicks);
            if (scheduled == null || scheduled.cancelled()) {
                REMOVAL_TOKENS.remove(tokenKey, token);
            }
        } catch (Throwable ignored) {
            REMOVAL_TOKENS.remove(tokenKey, token);
        }
    }

    private void removeToast(Player target, String key, String tokenKey, UUID token) {
        if (!REMOVAL_TOKENS.remove(tokenKey, token)) {
            return;
        }
        try {
            invokeBridge("remove", target, key, "", "", new ItemStack(Material.BOOK), DEFAULT_FRAME);
        } catch (Throwable ignored) {
            FailureRecorder.recordIgnoredFailure("EmakiCodex", "ShowAchievementToastStage.java#2", ignored);
        }
    }

    private static String rootMessage(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    private static Player player(CoreActionSubject subject) {
        return subject != null && subject.entityOrNull() instanceof Player resolved ? resolved : null;
    }
}
