package emaki.jiuwu.craft.chat.apiimpl;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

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
import emaki.jiuwu.craft.chat.api.session.ChatScope;
import emaki.jiuwu.craft.chat.api.session.ChatSessionService;
import emaki.jiuwu.craft.chat.api.session.ChatSessionView;
import emaki.jiuwu.craft.chat.api.tag.ChatTagService;
import emaki.jiuwu.craft.chat.channel.ChannelRegistry;
import emaki.jiuwu.craft.chat.tag.ChatTagRegistry;
import emaki.jiuwu.craft.chat.config.AppConfig.ChannelDefinition;
import emaki.jiuwu.craft.chat.routing.RoutingEngine;
import emaki.jiuwu.craft.chat.state.PlayerChannelStateStore;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.log.LogTags;

public final class ChatApiService implements EmakiChatApiBridge {

    static final int MAX_QUEUE_PER_CHAT = 1024;
    private static final String ALL = "*";

    private final ChannelRegistry registry;
    private final DynamicSessionRegistry dynamicSessions = new DynamicSessionRegistry();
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
    private final ChatTagRegistry tagRegistry;

    public ChatApiService(ChannelRegistry registry, PlayerChannelStateStore stateStore,
            EmakiScheduling scheduling, org.bukkit.plugin.Plugin plugin) {
        this.registry = registry;
        this.stateStore = stateStore;
        this.scheduling = scheduling;
        this.plugin = plugin;
        this.tagRegistry = new ChatTagRegistry(plugin);
        this.tagRegistry.registerBuiltins();
    }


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

    @Override
    public ChatTagService tags() {
        return tagRegistry;
    }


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

        @Override
        public Result<ChatSessionView> register(String chatId, String display, ChatScope scope) {
            return registerDynamicSession(chatId, display, scope);
        }

        @Override
        public Result<Integer> unregister(String chatId) {
            return unregisterDynamicSession(chatId);
        }

        @Override
        public Result<Integer> addMembers(String chatId, Collection<UUID> playerIds) {
            return mutateMembers(chatId, playerIds, true);
        }

        @Override
        public Result<Integer> removeMembers(String chatId, Collection<UUID> playerIds) {
            return mutateMembers(chatId, playerIds, false);
        }

        @Override
        public Result<Integer> setMembers(String chatId, Collection<UUID> playerIds) {
            return replaceMembers(chatId, playerIds);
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


    Result<ChatSessionView> sessionView(String chatId) {
        if (isBlank(chatId)) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "chatId 不能为空");
        }
        ChannelDefinition channel = registry.byId(chatId).orElse(null);
        if (channel != null) {
            return Result.ok(viewOf(channel));
        }
        DynamicSessionRegistry.DynamicSession dynamic = dynamicSessions.get(chatId);
        if (dynamic == null) {
            return Result.fail(ApiErrorCode.NOT_FOUND, "会话不存在: " + chatId);
        }
        return Result.ok(viewOfDynamic(dynamic));
    }

    Result<List<ChatSessionView>> listSessions() {
        List<ChatSessionView> views = new ArrayList<>();
        for (ChannelDefinition channel : registry.snapshot().values()) {
            views.add(viewOf(channel));
        }
        for (DynamicSessionRegistry.DynamicSession dynamic : dynamicSessions.snapshot().values()) {
            views.add(viewOfDynamic(dynamic));
        }
        views.sort(Comparator.comparing(ChatSessionView::chatId));
        return Result.ok(views);
    }

    Result<Integer> releaseSession(String chatId) {
        if (isBlank(chatId)) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "chatId 不能为空");
        }
        if (!sessionExists(chatId)) {
            return Result.fail(ApiErrorCode.NOT_FOUND, "会话不存在: " + chatId);
        }
        int cancelled = cancelBindings(chatId);
        int cleared = clearQueue(chatId);
        return Result.ok(cancelled + cleared);
    }

    Result<ChatSessionView> registerDynamicSession(String chatId, String display, ChatScope scope) {
        if (isBlank(chatId)) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "chatId 不能为空");
        }
        if (scope == null || !scope.isMembers()) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "动态会话仅支持 members 范围");
        }
        if (sessionExists(chatId)) {
            return Result.fail(ApiErrorCode.ALREADY_EXISTS, "会话已存在: " + chatId);
        }
        if (!dynamicSessions.register(chatId, display, scope)) {
            return Result.fail(ApiErrorCode.ALREADY_EXISTS, "会话已存在: " + chatId);
        }
        return Result.ok(viewOfDynamic(dynamicSessions.get(chatId)));
    }

    Result<Integer> unregisterDynamicSession(String chatId) {
        if (isBlank(chatId)) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "chatId 不能为空");
        }
        if (!dynamicSessions.contains(chatId)) {
            return Result.fail(ApiErrorCode.NOT_FOUND, "动态会话不存在: " + chatId);
        }
        int cancelled = cancelBindings(chatId);
        int cleared = clearQueue(chatId);
        dynamicSessions.unregister(chatId);
        return Result.ok(cancelled + cleared);
    }

    Result<Integer> mutateMembers(String chatId, Collection<UUID> playerIds, boolean add) {
        if (isBlank(chatId)) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "chatId 不能为空");
        }
        if (playerIds == null) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "playerIds 不能为空");
        }
        DynamicSessionRegistry.DynamicSession session = dynamicSessions.get(chatId);
        if (session == null) {
            return Result.fail(ApiErrorCode.NOT_FOUND, "动态会话不存在: " + chatId);
        }
        if (!session.scope().isMembers()) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "会话非成员名单范围: " + chatId);
        }
        int changed = add
                ? dynamicSessions.addMembers(chatId, playerIds)
                : dynamicSessions.removeMembers(chatId, playerIds);
        return Result.ok(Math.max(0, changed));
    }

    Result<Integer> replaceMembers(String chatId, Collection<UUID> playerIds) {
        if (isBlank(chatId)) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "chatId 不能为空");
        }
        if (playerIds == null) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "playerIds 不能为空");
        }
        DynamicSessionRegistry.DynamicSession session = dynamicSessions.get(chatId);
        if (session == null) {
            return Result.fail(ApiErrorCode.NOT_FOUND, "动态会话不存在: " + chatId);
        }
        if (!session.scope().isMembers()) {
            return Result.fail(ApiErrorCode.INVALID_ARGUMENT, "会话非成员名单范围: " + chatId);
        }
        Set<UUID> members = session.members();
        synchronized (members) {
            members.clear();
            for (UUID playerId : playerIds) {
                if (playerId != null) {
                    members.add(playerId);
                }
            }
            return Result.ok(members.size());
        }
    }

    private boolean sessionExists(String chatId) {
        return registry.byId(chatId).isPresent() || dynamicSessions.contains(chatId);
    }

    private ChatSessionView viewOfDynamic(DynamicSessionRegistry.DynamicSession session) {
        if (session == null) {
            return null;
        }
        int online = 0;
        for (UUID memberId : dynamicSessions.membersOf(session.chatId())) {
            if (Bukkit.getPlayer(memberId) != null) {
                online++;
            }
        }
        long queued;
        synchronized (lockOf(session.chatId())) {
            queued = queueOf(session.chatId()).size();
        }
        return session.toSessionView(online, queued,
                countListeners(session.chatId()), countTasks(session.chatId()));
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
        if (!sessionExists(chatId)) {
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
        if (!ALL.equals(chatId) && !sessionExists(chatId)) {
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
        if (!sessionExists(chatId)) {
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
        if (!sessionExists(chatId)) {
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


    public void pumpQueues(RoutingEngine routing) {
        if (routing == null) {
            return;
        }
        for (DynamicSessionRegistry.DynamicSession session : dynamicSessions.snapshot().values()) {
            String chatId = session.chatId();
            Set<UUID> members = dynamicSessions.membersOf(chatId);
            if (members.isEmpty()) {
                continue;
            }
            List<ChatMessage> due = new ArrayList<>();
            long now = System.currentTimeMillis();
            synchronized (lockOf(chatId)) {
                Queue<ChatMessage> queue = queueOf(chatId);
                while (!queue.isEmpty() && queue.peek().scheduledAt() <= now) {
                    due.add(queue.poll());
                }
            }
            for (ChatMessage message : due) {
                routing.deliverToMembers(session.display(), message.sender(), message.senderName(), message.content(), members);
                fireMessage(message);
            }
        }
    }

    public void clearDynamicSessions() {
        for (String chatId : dynamicSessions.snapshot().keySet()) {
            cancelBindings(chatId);
            clearQueue(chatId);
        }
        dynamicSessions.clear();
    }

    public void fireMessage(ChatMessage message) {
        fire(new ChatMessageEvent(message, System.currentTimeMillis()));
    }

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
            } catch (Throwable throwable) {
                LogTags.send(plugin, LogTag.CHAT, Level.WARNING, "chat.api_listener_failed",
                        Map.of("chat", event.chatId()), throwable);
            }
        }
    }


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
        } catch (Throwable throwable) {
            LogTags.send(plugin, LogTag.CHAT, Level.WARNING, "chat.api_task_failed",
                    Map.of("chat", handle.chatId()), throwable);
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
        for (Player player : Bukkit.getOnlinePlayers()) {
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
