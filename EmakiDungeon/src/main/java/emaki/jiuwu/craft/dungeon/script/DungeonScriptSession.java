package emaki.jiuwu.craft.dungeon.script;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Engine;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;

import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerHandler;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerSubscription;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.dungeon.audit.AuditService;
import emaki.jiuwu.craft.dungeon.flow.EventIngressKeys;
import emaki.jiuwu.craft.dungeon.flow.FlowControllers;
import emaki.jiuwu.craft.dungeon.flow.FlowRuntime;
import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;
import emaki.jiuwu.craft.dungeon.instance.EventIngress.IngressEvent;
import emaki.jiuwu.craft.dungeon.instance.WorldCommand;
import emaki.jiuwu.craft.dungeon.instance.WorldCommandTarget;
import emaki.jiuwu.craft.dungeon.trigger.TriggerType;
import emaki.jiuwu.craft.corelib.api.debug.FailureRecorder;
import java.time.Duration;
import java.util.LinkedHashMap;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.graalvm.polyglot.SourceSection;

public final class DungeonScriptSession implements AutoCloseable {

    private static final String LANGUAGE_ID = "js";
    private static final String PREAMBLE = """
            (() => {
              const waiters = new Map();
              let seq = 0;
              const parse = (raw) => {
                try { return JSON.parse(raw); } catch (e) { return { raw: String(raw) }; }
              };
              globalThis.onTrigger = (event, fn) => {
                if (typeof event !== 'string' || typeof fn !== 'function') {
                  throw new Error('onTrigger(event, handler)');
                }
                const wrapped = async (name, raw) => {
                  try {
                    const payload = parse(raw);
                    return await fn(payload);
                  } catch (e) {
                    dungeon.__reportError(String(name), String((e && e.stack) || e));
                  }
                };
                dungeon.__registerHandler(event, wrapped);
              };
              globalThis.waitFor = (event) => new Promise((resolve) => {
                if (typeof event !== 'string') {
                  throw new Error('waitFor(event)');
                }
                dungeon.__subscribe(event);
                const id = 'wait_' + (++seq);
                if (!waiters.has(event)) {
                  waiters.set(event, []);
                }
                waiters.get(event).push({ id: id, resolve: resolve });
              });
              globalThis.__resolveWaiters = (name, raw) => {
                const list = waiters.get(name);
                if (!list || list.length === 0) {
                  return;
                }
                waiters.delete(name);
                const payload = parse(raw);
                for (const waiter of list) {
                  waiter.resolve(payload);
                }
              };
            })();
            """;

    private final DungeonInstance instance;
    private final FlowRuntime runtime;
    private final FlowControllers controllers;
    private final MessageAccess messages;
    private final DebugLoggerAccess debug;
    private final ScheduledExecutorService watchdog;
    private final Engine engine;
    private final long timeoutMs;
    private final boolean failOnError;
    private final String scriptName;
    private final AuditService audit;
    private final Plugin plugin;
    private final EntryRegistry entries = new EntryRegistry();
    private final Map<String, CopyOnWriteArrayList<Value>> handlers = new ConcurrentHashMap<>();
    private final Map<String, CoreTriggerSubscription> subscriptions = new ConcurrentHashMap<>();
    private final Object contextLock = new Object();
    private final ThreadLocal<Boolean> immediateDispatch = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private volatile Context context;
    private volatile boolean disabled;
    private volatile boolean closed;
    private volatile String lastError = "";

    DungeonScriptSession(DungeonInstance instance,
            FlowRuntime runtime,
            FlowControllers controllers,
            Engine engine,
            MessageAccess messages,
            DebugLoggerAccess debug,
            ScheduledExecutorService watchdog,
            long timeoutMs,
            boolean failOnError,
            String scriptName,
            AuditService audit,
            Plugin plugin) {
        this.instance = instance;
        this.runtime = runtime;
        this.controllers = controllers;
        this.engine = engine;
        this.messages = messages;
        this.debug = debug;
        this.watchdog = watchdog;
        this.timeoutMs = timeoutMs;
        this.failOnError = failOnError;
        this.scriptName = scriptName;
        this.audit = audit;
        this.plugin = plugin;
    }

    boolean load(String source) {
        try {
            Context built = Context.newBuilder(LANGUAGE_ID)
                    .engine(engine)
                    .allowHostAccess(HostAccess.EXPLICIT)
                    .allowHostClassLookup(className -> false)
                    .build();
            context = built;
            built.getBindings(LANGUAGE_ID).putMember("dungeon",
                    new ScriptHostObject(this, runtime, controllers, instance));
            built.eval(Source.newBuilder(LANGUAGE_ID, PREAMBLE, "emd_script_preamble").build());
            built.eval(Source.newBuilder(LANGUAGE_ID, source, scriptName).build());
            return true;
        } catch (PolyglotException exception) {
            lastError = describe(exception);
            return false;
        } catch (IOException | RuntimeException exception) {
            lastError = String.valueOf(exception.getMessage());
            return false;
        }
    }

    public String lastError() {
        return lastError;
    }

    public DungeonInstance instance() {
        return instance;
    }

    public FlowRuntime runtime() {
        return runtime;
    }

    public FlowControllers controllers() {
        return controllers;
    }

    public EntryRegistry entries() {
        return entries;
    }

    public String scriptName() {
        return scriptName;
    }

    public boolean isDisabled() {
        return disabled;
    }

    void registerHandler(String event, Value handler) {
        TriggerType type = TriggerType.valueOf(event);
        ensureSubscribed(type);
        handlers.computeIfAbsent(event, key -> new CopyOnWriteArrayList<>()).add(handler);
    }

    boolean subscribe(String event) {
        if (event == null || event.isBlank()) {
            return false;
        }
        TriggerType type;
        try {
            type = TriggerType.valueOf(event);
        } catch (IllegalArgumentException exception) {
            return false;
        }
        return ensureSubscribed(type);
    }

    private boolean ensureSubscribed(TriggerType type) {
        if (closed || disabled) {
            return false;
        }
        String key = type.name();
        if (subscriptions.containsKey(key)) {
            return true;
        }
        CoreTriggerSubscription handle = EmakiCoreLibApi.subscribeTrigger(plugin, type.coreId(), false,
                context -> handleCoreTrigger(type, context));
        if (!handle.successful()) {
            debug.log("dungeon", (UUID) null, "script_trigger_subscribe_failed",
                    Map.of("instance", instance.instanceId(), "trigger", type.coreId(),
                            "reason", handle.reasonKey()));
            return false;
        }
        CoreTriggerSubscription previous = subscriptions.putIfAbsent(key, handle);
        if (previous != null) {
            handle.close();
            return true;
        }
        if (closed || disabled) {
            subscriptions.remove(key, handle);
            handle.close();
            return false;
        }
        return true;
    }

    private CompletableFuture<Boolean> handleCoreTrigger(TriggerType type,
            CoreTriggerHandler.CoreTriggerContext context) {
        if (closed || disabled || context == null) {
            return CompletableFuture.completedFuture(Boolean.FALSE);
        }
        String scope = context.scope();
        boolean immediate = false;
        boolean matches;
        if (scope.startsWith("instance-now:")) {
            immediate = true;
            matches = instance.instanceId().equals(scope.substring(13));
        } else if (scope.startsWith("instance:")) {
            matches = instance.instanceId().equals(scope.substring(9));
        } else if (scope.startsWith("dungeon:")) {
            matches = instance.dungeonId().equals(scope.substring(8));
        } else {
            matches = false;
        }
        if (!matches) {
            return CompletableFuture.completedFuture(Boolean.FALSE);
        }
        Map<String, String> values = new LinkedHashMap<>(context.variables());
        if (immediate) {
            immediateDispatch.set(Boolean.TRUE);
            try {
                dispatchTrigger(type.name(), values);
            } finally {
                immediateDispatch.remove();
            }
        } else {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("trigger", type.name());
            payload.put("ctx", values);
            instance.ingress().post(new IngressEvent(EventIngressKeys.SCRIPT_TRIGGER,
                    type.name(), payload));
        }
        return CompletableFuture.completedFuture(Boolean.FALSE);
    }

    void hint(String text, String channel) {
        if (Boolean.TRUE.equals(immediateDispatch.get())) {
            runtime.scriptHintNow(text, channel);
        } else {
            runtime.scriptHint(text, channel);
        }
    }

    void onScriptError(String trigger, String detail) {
        fail(trigger == null ? "-" : trigger, detail);
    }

    void onTakeover() {
        debug.log("dungeon", (UUID) null, "script_takeover", Map.of(
                "instance", instance.instanceId(),
                "dungeon", instance.dungeonId()));
        if (audit != null) {
            audit.write("script", Map.of(
                    "event", "takeover",
                    "instance", instance.instanceId(),
                    "dungeon", instance.dungeonId(),
                    "script", scriptName));
        }
    }

    void onEntryRegistered(String entryId) {
        debug.log("dungeon", (UUID) null, "script_entry_registered", Map.of(
                "instance", instance.instanceId(),
                "entry", entryId));
    }

    void onEntriesCleared() {
        debug.log("dungeon", (UUID) null, "script_entry_cleared", Map.of(
                "instance", instance.instanceId(),
                "count", String.valueOf(entries.size())));
    }

    public void onIngress(IngressEvent event) {
        if (event == null || event.trigger() == null) {
            return;
        }
        if (EventIngressKeys.SCRIPT_TRIGGER.equals(event.trigger())) {
            Map<String, String> context = Map.of();
            Object raw = event.payload().get("ctx");
            if (raw instanceof Map<?, ?> map) {
                Map<String, String> parsed = new LinkedHashMap<>();
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    if (entry.getKey() != null && entry.getValue() != null) {
                        parsed.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
                    }
                }
                context = parsed;
            }
            dispatchTrigger(event.sourceId(), context);
        }
    }

    void dispatchTrigger(String triggerName, Map<String, String> context) {
        if (closed || disabled || triggerName == null || context == null) {
            return;
        }
        String json = toJson(triggerName, context);
        synchronized (contextLock) {
            if (closed || disabled) {
                return;
            }
            runSegment(triggerName, () -> callGuest("__resolveWaiters", triggerName, json));
            CopyOnWriteArrayList<Value> registered = handlers.get(triggerName);
            if (registered == null || registered.isEmpty() || disabled) {
                return;
            }
            for (Value handler : registered) {
                if (disabled || closed) {
                    break;
                }
                runSegment(triggerName, () -> handler.execute(triggerName, json));
            }
        }
    }

    private void callGuest(String function, String triggerName, String json) {
        Context current = context;
        if (current == null) {
            return;
        }
        Value target = current.getBindings(LANGUAGE_ID).getMember(function);
        if (target != null && target.canExecute()) {
            target.execute(triggerName, json);
        }
    }

    private void runSegment(String triggerName, Runnable body) {
        Context current = context;
        if (current == null || disabled || closed) {
            return;
        }
        AtomicBoolean interrupted = new AtomicBoolean(false);
        ScheduledFuture<?> killer = null;
        try {
            killer = watchdog.schedule(() -> {
                interrupted.set(true);
                try {
                    current.interrupt(Duration.ofMillis(100));
                } catch (Exception ignored) {
                    FailureRecorder.recordIgnoredFailure("EmakiDungeon", "DungeonScriptSession.java#1", ignored);
                }
            }, timeoutMs, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException ignored) {
            FailureRecorder.recordIgnoredFailure("EmakiDungeon", "DungeonScriptSession.java#2", ignored);
        }
        try {
            body.run();
        } catch (PolyglotException exception) {
            if (interrupted.get()) {
                fail(triggerName, "timeout " + timeoutMs + "ms");
            } else {
                fail(triggerName, describe(exception));
            }
        } catch (RuntimeException exception) {
            if (interrupted.get() || Thread.currentThread().isInterrupted()) {
                fail(triggerName, "timeout " + timeoutMs + "ms");
            } else {
                fail(triggerName, String.valueOf(exception.getMessage()));
            }
        } finally {
            if (killer != null) {
                killer.cancel(false);
            }
        }
    }

    private void fail(String triggerName, String detail) {
        if (disabled || closed) {
            return;
        }
        disabled = true;
        runtime.setScriptTakeover(false);
        messages.warning(null, "console.script_stopped", Map.of(
                "instance", instance.instanceId(),
                "script", scriptName,
                "trigger", triggerName == null ? "-" : triggerName,
                "error", detail == null || detail.isBlank() ? "-" : detail));
        debug.log("dungeon", (UUID) null, "script_stopped", Map.of(
                "instance", instance.instanceId(),
                "script", scriptName));
        if (audit != null) {
            audit.write("script", Map.of(
                    "event", "stopped",
                    "instance", instance.instanceId(),
                    "dungeon", instance.dungeonId(),
                    "script", scriptName,
                    "trigger", triggerName == null ? "-" : triggerName,
                    "error", detail == null || detail.isBlank() ? "-" : detail));
        }
        instance.commands().submit(new WorldCommand() {
            @Override
            public int blockCost() {
                return 0;
            }

            @Override
            public WorldCommandTarget target() {
                return WorldCommandTarget.LOCATION;
            }

            @Override
            public String worldName() {
                return instance.instanceId();
            }

            @Override
            public void execute() {
                World world = Bukkit.getWorld(instance.instanceId());
                if (world == null) {
                    return;
                }
                List<UUID> audience = new ArrayList<>();
                for (Player member : world.getPlayers()) {
                    audience.add(member.getUniqueId());
                }
                for (UUID memberId : audience) {
                    submitStoppedChat(memberId);
                }
            }
        });
        if (failOnError && controllers != null) {
            controllers.triggerFail(runtime, "script_error");
        }
    }

    private void submitStoppedChat(UUID playerId) {
        instance.commands().submit(new WorldCommand() {
            @Override
            public int blockCost() {
                return 0;
            }

            @Override
            public WorldCommandTarget target() {
                return WorldCommandTarget.ENTITY;
            }

            @Override
            public UUID entityId() {
                return playerId;
            }

            @Override
            public void execute() {
                Player member = Bukkit.getPlayer(playerId);
                if (member != null) {
                    messages.send(member, "script.stopped_chat", Map.of());
                }
            }
        });
    }

    private String describe(PolyglotException exception) {
        String message = exception.getMessage();
        String text = message == null || message.isBlank() ? exception.toString() : message;
        SourceSection location = exception.getSourceLocation();
        if (location != null) {
            String locationText = location.toString();
            if (locationText != null && !locationText.isBlank()) {
                return text + " (" + locationText + ")";
            }
        }
        return text;
    }

    private static String toJson(String trigger, Map<String, String> context) {
        StringBuilder builder = new StringBuilder(64);
        builder.append("{\"trigger\":").append(quote(trigger == null ? "" : trigger));
        for (Map.Entry<String, String> entry : context.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                continue;
            }
            builder.append(',').append(quote(entry.getKey())).append(':').append(quote(entry.getValue()));
        }
        return builder.append('}').toString();
    }

    private static String quote(String value) {
        StringBuilder builder = new StringBuilder(value.length() + 2).append('"');
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '"' -> builder.append("\\\"");
                case '\\' -> builder.append("\\\\");
                case '\n' -> builder.append("\\n");
                case '\r' -> builder.append("\\r");
                case '\t' -> builder.append("\\t");
                default -> {
                    if (character < 0x20) {
                        builder.append(String.format("\\u%04x", (int) character));
                    } else {
                        builder.append(character);
                    }
                }
            }
        }
        return builder.append('"').toString();
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        if (entries.size() > 0) {
            onEntriesCleared();
        }
        closed = true;
        for (CoreTriggerSubscription subscription : subscriptions.values()) {
            try {
                subscription.close();
            } catch (RuntimeException ignored) {
                FailureRecorder.recordIgnoredFailure("EmakiDungeon", "DungeonScriptSession.java#4", ignored);
            }
        }
        subscriptions.clear();
        entries.clear();
        handlers.clear();
        synchronized (contextLock) {
            Context current = context;
            context = null;
            if (current != null) {
                try {
                    current.close();
                } catch (RuntimeException ignored) {
                    FailureRecorder.recordIgnoredFailure("EmakiDungeon", "DungeonScriptSession.java#3", ignored);
                }
            }
        }
    }

    UUID anyPlayer() {
        World world = Bukkit.getWorld(instance.instanceId());
        if (world == null) {
            return null;
        }
        for (Player member : world.getPlayers()) {
            return member.getUniqueId();
        }
        return null;
    }

    int playerCount() {
        World world = Bukkit.getWorld(instance.instanceId());
        return world == null ? 0 : world.getPlayers().size();
    }
}
