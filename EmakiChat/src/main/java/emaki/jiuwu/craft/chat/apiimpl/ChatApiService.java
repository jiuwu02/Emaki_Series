package emaki.jiuwu.craft.chat.apiimpl;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import emaki.jiuwu.craft.chat.api.EmakiChatApiBridge;
import emaki.jiuwu.craft.chat.api.event.ChatEvent;
import emaki.jiuwu.craft.chat.api.event.ChatEventBus;
import emaki.jiuwu.craft.chat.api.event.ChatEventListener;
import emaki.jiuwu.craft.chat.api.event.ChatMessageEvent;
import emaki.jiuwu.craft.chat.api.event.ChatSessionStateEvent;
import emaki.jiuwu.craft.chat.api.event.ChatTaskHandle;
import emaki.jiuwu.craft.chat.api.event.Subscription;
import emaki.jiuwu.craft.chat.api.message.ChatMessage;
import emaki.jiuwu.craft.chat.api.message.MessageQueueService;
import emaki.jiuwu.craft.chat.api.result.ApiErrorCode;
import emaki.jiuwu.craft.chat.api.result.Result;
import emaki.jiuwu.craft.chat.api.session.ChatSessionService;
import emaki.jiuwu.craft.chat.api.session.ChatSessionView;
import emaki.jiuwu.craft.chat.channel.ChannelRegistry;
import emaki.jiuwu.craft.chat.config.AppConfig.ChannelDefinition;
import emaki.jiuwu.craft.chat.state.PlayerChannelStateStore;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;

/**
 * EmakiChat API 运行时实现: 订阅表 / 消息队列 / 回调任务均按会话 (chatId) 分片登记,
 * 支持按 chatId 精准取消与资源释放。
 *
 * <p>三个服务接口由内部实现类承接 (桥接方法与服务方法同名, 单类直接实现会签名冲突),
 * 共享本类的并发注册表。事件派发逐监听器隔离异常。消息队列每会话上限
 * {@value #MAX_QUEUE_PER_CHAT} 条, 满时返回 {@code QUEUE_FULL}。</p>
 */
public final class ChatApiService implements EmakiChatApiBridge {

    /** 每会话消息队列容量上限。 */
    static final int MAX_QUEUE_PER_CHAT = 1024;
    /** 全局订阅的会话键。 */
    private static final String ALL = "*";

    private final ChannelRegistry registry;
    private final PlayerChannelStateStore stateStore;
    private final EmakiScheduling scheduling;
    private final org.bukkit.plugin.Plugin plugin;
    private final ConcurrentMap<String, CopyOnWriteArrayList<SubscriptionImpl>> subscriptions =
            new ConcurrentHashMap<>();
    private final ConcurrentMap<String, CopyOnWriteArrayList<TaskImpl>> tasks = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Queue<ChatMessage>> queues = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Object> queueLocks = new ConcurrentHashMap<>();
    private final AtomicLong messageIds = new AtomicLong();

    private final ChatSessionService sessionService = new SessionServiceImpl();
    private final MessageQueueService messageService = new MessageQueueImpl();
    private final ChatEventBus eventBus = new EventBusImpl();

    public ChatApiService(ChannelRegistry registry, PlayerChannelStateStore stateStore,
            EmakiScheduling scheduling, org.bukkit.plugin.Plugin plugin) {
        this.registry = registry;
        this.stateStore = stateStore;
        this.scheduling = scheduling;
        this.plugin = plugin;
    }

    // ---- EmakiChatApiBridge ----

    @Override
    public ChatSessionService sessions() {
        return sessionService;
    }

    @Override
    public MessageQueueService messages() {
        return messageService;
    }

    @Override
    public ChatEventBus events() {
        return eventBus;
    }

    // ---- 服务实现 (内部类委托) ----

    private final class SessionServiceImpl implements ChatSessionService {

        @Override
        public Result<ChatSessionView> session(String chatId) {
            return sessionView(chatId);
        }

        @Override
        public Result<List<ChatSessionView>> sessions() {
            return listSessions();
        }

        @Override
        public Result<Integer> release(String chatId) {
            return releaseSession(chatId);
        }
    }

    private final class MessageQueueImpl implements MessageQueueService {

        @Override
        public Result<ChatMessage> enqueue(String chatId, UUID sender, String senderName,
                String content, long delayMillis) {
            return enqueueMessage(chatId, sender, senderName, content, delayMillis);
        }

        @Override
        public Result<Long> size(String chatId) {
            return queueSize(chatId);
        }

        @Override
        public Result<List<ChatMessage>> pending(String chatId) {
            return pendingMessages(chatId);
        }

        @Override
        public Result<ChatMessage> poll(String chatId) {
            return pollMessage(chatId);
        }

        @Override
        public Result<Integer> clear(String chatId) {
            return clearMessages(chatId);
        }
    }

    private final class EventBusImpl implements ChatEventBus {

        @Override
        public Result<Subscription> subscribe(String chatId, ChatEventListener listener) {
            return subscribeListener(chatId, listener);
        }

        @Override
        public Result<Boolean> unsubscribe(Subscription subscription) {
            return unsubscribeListener(subscription);
        }

        @Override
        public Result<Integer> cancelChatEvents(String chatId) {
            return cancelChatBindings(chatId);
        }

        @Override
        public Result<ChatTaskHandle> schedule(String chatId, Runnable task,
                long delayMillis, long periodMillis) {
            return scheduleTask(chatId, task, delayMillis, periodMillis);
        }
    }

    // ---- 核心实现 ----

    Result<ChatSessionView> sessionView(String chatId) {
        if (isBlank(chatId)) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "chatId 不能为空");
        }
        ChannelDefinition channel = registry.byId(chatId).orElse(null);
        if (channel == null) {
            return Result.fail(ApiErrorCode.NOT_FOUND, "会话不存在: " + chatId);
        }
        return Result.ok(viewOf(channel));
    }

    Result<List<ChatSessionView>> listSessions() {
        List<ChatSessionView> views = new ArrayList<>();
        for (ChannelDefinition channel : registry.snapshot().values()) {
            views.add(viewOf(channel));
        }
        views.sort(Comparator.comparing(ChatSessionView::chatId));
        return Result.ok(views);
    }

    Result<Integer> releaseSession(String chatId) {
        if (isBlank(chatId)) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "chatId 不能为空");
        }
        if (registry.byId(chatId).isEmpty()) {
            return Result.fail(ApiErrorCode.NOT_FOUND, "会话不存在: " + chatId);
        }
        int cancelled = cancelBindings(chatId);
        int cleared = clearQueue(chatId);
        return Result.ok(cancelled + cleared);
    }

    Result<ChatMessage> enqueueMessage(String chatId, UUID sender, String senderName,
            String content, long delayMillis) {
        if (isBlank(chatId)) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "chatId 不能为空");
        }
        if (senderName == null || content == null || content.isBlank()) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "senderName/content 不能为空");
        }
        if (delayMillis < 0) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "delayMillis 不得为负");
        }
        if (registry.byId(chatId).isEmpty()) {
            return Result.fail(ApiErrorCode.NOT_FOUND, "会话不存在: " + chatId);
        }
        long now = System.currentTimeMillis();
        ChatMessage message = new ChatMessage(String.valueOf(messageIds.incrementAndGet()), chatId,
                sender, senderName, content, now, now + delayMillis);
        synchronized (lockOf(chatId)) {
            Queue<ChatMessage> queue = queueOf(chatId);
            if (queue.size() >= MAX_QUEUE_PER_CHAT) {
                return Result.fail(ApiErrorCode.QUEUE_FULL,
                        "会话队列已满 (" + MAX_QUEUE_PER_CHAT + "): " + chatId);
            }
            queue.add(message);
        }
        return Result.ok(message);
    }

    Result<Long> queueSize(String chatId) {
        if (isBlank(chatId)) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "chatId 不能为空");
        }
        synchronized (lockOf(chatId)) {
            return Result.ok((long) queueOf(chatId).size());
        }
    }

    Result<List<ChatMessage>> pendingMessages(String chatId) {
        if (isBlank(chatId)) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "chatId 不能为空");
        }
        synchronized (lockOf(chatId)) {
            return Result.ok(List.copyOf(queueOf(chatId)));
        }
    }

    Result<ChatMessage> pollMessage(String chatId) {
        if (isBlank(chatId)) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "chatId 不能为空");
        }
        synchronized (lockOf(chatId)) {
            ChatMessage message = queueOf(chatId).poll();
            return message == null
                    ? Result.fail(ApiErrorCode.NOT_FOUND, "队列为空: " + chatId)
                    : Result.ok(message);
        }
    }

    Result<Integer> clearMessages(String chatId) {
        if (isBlank(chatId)) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "chatId 不能为空");
        }
        return Result.ok(clearQueue(chatId));
    }

    Result<Subscription> subscribeListener(String chatId, ChatEventListener listener) {
        if (isBlank(chatId) || listener == null) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "chatId/listener 不能为空");
        }
        if (!ALL.equals(chatId) && registry.byId(chatId).isEmpty()) {
            return Result.fail(ApiErrorCode.NOT_FOUND, "会话不存在: " + chatId);
        }
        SubscriptionImpl subscription = new SubscriptionImpl(chatId, listener);
        subscriptions.computeIfAbsent(chatId, key -> new CopyOnWriteArrayList<>()).add(subscription);
        return Result.ok(subscription);
    }

    Result<Boolean> unsubscribeListener(Subscription subscription) {
        if (subscription == null) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "subscription 不能为空");
        }
        return Result.ok(deactivate(subscription));
    }

    Result<Integer> cancelChatBindings(String chatId) {
        if (isBlank(chatId)) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "chatId 不能为空");
        }
        if (ALL.equals(chatId)) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "cancelChatEvents 不接受通配会话 '*'");
        }
        if (registry.byId(chatId).isEmpty()) {
            return Result.fail(ApiErrorCode.NOT_FOUND, "会话不存在: " + chatId);
        }
        return Result.ok(cancelBindings(chatId));
    }

    Result<ChatTaskHandle> scheduleTask(String chatId, Runnable task, long delayMillis, long periodMillis) {
        if (isBlank(chatId) || task == null) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "chatId/task 不能为空");
        }
        if (delayMillis < 0) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "delayMillis 不得为负");
        }
        if (registry.byId(chatId).isEmpty()) {
            return Result.fail(ApiErrorCode.NOT_FOUND, "会话不存在: " + chatId);
        }
        TaskImpl handle = new TaskImpl(chatId, periodMillis <= 0);
        TaskToken token = periodMillis > 0
                ? scheduling.runGlobalTimer(plugin, () -> runTask(handle, task),
                        ticks(delayMillis), ticks(periodMillis))
                : scheduling.runAsyncLater(plugin, () -> runTask(handle, task), delayMillis,
                        java.util.concurrent.TimeUnit.MILLISECONDS);
        handle.bind(token);
        tasks.computeIfAbsent(chatId, key -> new CopyOnWriteArrayList<>()).add(handle);
        return Result.ok(handle);
    }

    // ---- 事件派发 (EmakiChat 内部调用) ----

    /** 投递完成后派发消息事件 (RoutingEngine 调用)。 */
    public void fireMessage(ChatMessage message) {
        fire(new ChatMessageEvent(message, System.currentTimeMillis()));
    }

    /** 频道启停后派发状态事件 (命令层调用)。 */
    public void fireSessionState(String chatId, boolean enabled) {
        fire(new ChatSessionStateEvent(chatId, enabled, System.currentTimeMillis()));
    }

    private void fire(ChatEvent event) {
        List<SubscriptionImpl> targets = new ArrayList<>();
        List<SubscriptionImpl> exact = subscriptions.get(event.chatId());
        if (exact != null) {
            targets.addAll(exact);
        }
        List<SubscriptionImpl> wildcard = subscriptions.get(ALL);
        if (wildcard != null) {
            targets.addAll(wildcard);
        }
        for (SubscriptionImpl subscription : targets) {
            if (!subscription.active()) {
                continue;
            }
            try {
                subscription.listener().onEvent(event);
            } catch (Throwable ignored) {
                // 单个监听器异常隔离, 不影响其余监听器
            }
        }
    }

    // ---- 内部工具 ----

    private int cancelBindings(String chatId) {
        int cancelled = 0;
        List<SubscriptionImpl> byChat = subscriptions.remove(chatId);
        if (byChat != null) {
            for (SubscriptionImpl subscription : byChat) {
                if (subscription.deactivate()) {
                    cancelled++;
                }
            }
        }
        List<TaskImpl> taskList = tasks.remove(chatId);
        if (taskList != null) {
            for (TaskImpl task : taskList) {
                if (task.deactivate()) {
                    task.cancelToken();
                    cancelled++;
                }
            }
        }
        return cancelled;
    }

    private int clearQueue(String chatId) {
        synchronized (lockOf(chatId)) {
            Queue<ChatMessage> queue = queues.get(chatId);
            int size = queue == null ? 0 : queue.size();
            if (queue != null) {
                queue.clear();
            }
            return size;
        }
    }

    private boolean deactivate(Subscription subscription) {
        if (!(subscription instanceof SubscriptionImpl impl)) {
            return false;
        }
        boolean deactivated = impl.deactivate();
        List<SubscriptionImpl> list = subscriptions.get(impl.chatId());
        if (list != null) {
            list.remove(impl);
        }
        return deactivated;
    }

    private void runTask(TaskImpl handle, Runnable task) {
        if (!handle.active()) {
            return;
        }
        try {
            task.run();
        } catch (Throwable ignored) {
            // 回调异常隔离
        }
        if (handle.oneShot()) {
            handle.deactivate();
            List<TaskImpl> list = tasks.get(handle.chatId());
            if (list != null) {
                list.remove(handle);
            }
        }
    }

    private ChatSessionView viewOf(ChannelDefinition channel) {
        int listenerCount = countListeners(channel.id());
        int taskCount = countTasks(channel.id());
        long queued;
        synchronized (lockOf(channel.id())) {
            queued = queueOf(channel.id()).size();
        }
        int receivers = 0;
        for (org.bukkit.entity.Player player : org.bukkit.Bukkit.getOnlinePlayers()) {
            if (channel.isForced() || !stateStore.get(player.getUniqueId()).hidden(channel.id())) {
                receivers++;
            }
        }
        return new ChatSessionView(channel.id(), channel.display(), channel.scopeType(),
                channel.scopeValue(), channel.enabled(), channel.isForced(),
                receivers, queued, listenerCount, taskCount);
    }

    private int countListeners(String chatId) {
        int count = subscriptions.getOrDefault(chatId, new CopyOnWriteArrayList<>()).size();
        count += subscriptions.getOrDefault(ALL, new CopyOnWriteArrayList<>()).size();
        return count;
    }

    private int countTasks(String chatId) {
        return tasks.getOrDefault(chatId, new CopyOnWriteArrayList<>()).size();
    }

    private Queue<ChatMessage> queueOf(String chatId) {
        return queues.computeIfAbsent(chatId, key -> new ArrayDeque<>());
    }

    private Object lockOf(String chatId) {
        return queueLocks.computeIfAbsent(chatId, key -> new Object());
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private static long ticks(long millis) {
        return Math.max(1, millis / 50);
    }

    /** 会话回调任务句柄实现。 */
    private static final class TaskImpl implements ChatTaskHandle {

        private final String chatId;
        private final AtomicBoolean active = new AtomicBoolean(true);
        private final boolean oneShot;
        private volatile TaskToken token;

        TaskImpl(String chatId, boolean oneShot) {
            this.chatId = chatId;
            this.oneShot = oneShot;
        }

        void bind(TaskToken token) {
            this.token = token;
        }

        boolean oneShot() {
            return oneShot;
        }

        boolean deactivate() {
            return active.compareAndSet(true, false);
        }

        void cancelToken() {
            TaskToken current = token;
            if (current != null) {
                current.cancel();
            }
        }

        @Override
        public String chatId() {
            return chatId;
        }

        @Override
        public boolean active() {
            return active.get();
        }

        @Override
        public void cancel() {
            if (deactivate()) {
                cancelToken();
            }
        }
    }

    /** 事件订阅句柄实现。 */
    private static final class SubscriptionImpl implements Subscription {

        private final String chatId;
        private final ChatEventListener listener;
        private final AtomicBoolean active = new AtomicBoolean(true);

        SubscriptionImpl(String chatId, ChatEventListener listener) {
            this.chatId = chatId;
            this.listener = listener;
        }

        ChatEventListener listener() {
            return listener;
        }

        boolean deactivate() {
            return active.compareAndSet(true, false);
        }

        @Override
        public String chatId() {
            return chatId;
        }

        @Override
        public boolean active() {
            return active.get();
        }

        @Override
        public void close() {
            deactivate();
        }
    }
}
