package emaki.jiuwu.craft.corelib.trigger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import java.util.logging.Level;

import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.CoreLibConfig;
import emaki.jiuwu.craft.corelib.api.trigger.CoreCronSubscription;
import emaki.jiuwu.craft.corelib.api.trigger.CoreDeathContextProvider;
import emaki.jiuwu.craft.corelib.api.trigger.CoreDeathContextRegistration;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerCategory;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerHandler;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerKind;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerSubscription;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.schedule.cron.CronParseException;
import emaki.jiuwu.craft.corelib.api.schedule.cron.CronScheduler;
import emaki.jiuwu.craft.corelib.api.schedule.cron.CronTaskHandle;
import emaki.jiuwu.craft.corelib.api.log.LogTags;

public final class BuiltinTriggerCenter {

    private static final long CANCEL_WAIT_MILLIS = 40L;

    private static final Listener TIMER_MARKER = new Listener() {
    };

    private final Plugin plugin;
    private final BuiltinTriggerSources sources;
    private final Map<String, List<Entry>> subscriptions = new LinkedHashMap<>();
    private final Map<String, Listener> mounted = new LinkedHashMap<>();
    private final Map<String, CronEntry> cronEntries = new LinkedHashMap<>();
    private final Map<String, DeathContextEntry> deathContextEntries = new LinkedHashMap<>();
    private final CronScheduler cronScheduler = new CronScheduler();
    private volatile Supplier<CoreLibConfig.TriggersConfig> triggersConfig = CoreLibConfig.TriggersConfig::defaults;

    public BuiltinTriggerCenter(Plugin plugin, BuiltinTriggerSources sources) {
        this.plugin = plugin;
        this.sources = sources;
    }

    public void bindTriggersConfig(Supplier<CoreLibConfig.TriggersConfig> supplier) {
        this.triggersConfig = supplier == null ? CoreLibConfig.TriggersConfig::defaults : supplier;
    }

    public boolean timerRunning() {
        return sources.isTimerRunning();
    }

    public long timerIntervalTicks() {
        return sources.effectiveTimerIntervalTicks();
    }

    public boolean triggerEnabled(String triggerId) {
        CoreLibConfig.TriggersConfig config = triggersConfig.get();
        return config == null || config.enabled(triggerId);
    }

    public synchronized CoreDeathContextRegistration registerDeathContext(Plugin owner,
            CoreDeathContextProvider provider) {
        if (owner == null || provider == null) {
            return CoreDeathContextRegistration.unavailable("corelib.death_context.invalid_input");
        }
        String ownerName = owner.getName();
        DeathContextEntry entry = new DeathContextEntry(owner, provider);
        deathContextEntries.put(ownerName, entry);
        return new DeathContextHandle(this, ownerName, entry);
    }

    private synchronized void unregisterDeathContext(String ownerName, DeathContextEntry entry) {
        if (deathContextEntries.get(ownerName) == entry) {
            deathContextEntries.remove(ownerName);
        }
    }

    public Map<String, String> deathVariables(UUID playerId) {
        List<DeathContextEntry> entries;
        synchronized (this) {
            entries = List.copyOf(deathContextEntries.values());
        }
        if (entries.isEmpty()) {
            return Map.of();
        }
        Map<String, String> merged = new LinkedHashMap<>();
        for (DeathContextEntry entry : entries) {
            if (!entry.owner().isEnabled()) {
                continue;
            }
            try {
                Map<String, String> contributed = entry.provider().deathVariables(playerId);
                if (contributed != null) {
                    merged.putAll(contributed);
                }
            } catch (RuntimeException exception) {
                LogTags.send(plugin, LogTag.TRIGGER, Level.WARNING, "trigger.death_context_failed",
                        Map.of("owner", entry.owner().getName()), exception);
            }
        }
        return merged;
    }

    public CoreCronSubscription subscribeCron(Plugin owner, String triggerId, String expression,
            int maxExecutions, CoreTriggerHandler handler) {
        if (owner == null || handler == null) {
            return CoreCronSubscription.unavailable("corelib.cron.subscribe.invalid_input");
        }
        if (expression == null || expression.isBlank()) {
            return CoreCronSubscription.unavailable("corelib.cron.subscribe.blank_expression");
        }
        String resolvedId = triggerId == null ? "" : triggerId;
        CronTaskHandle handle;
        try {
            handle = cronScheduler.schedule(plugin, expression, Math.max(0, maxExecutions), () -> {
                CoreTriggerHandler.CoreTriggerContext context = new CoreTriggerHandler.CoreTriggerContext(
                        resolvedId, null, null, Map.of());
                try {
                    handler.handle(context);
                } catch (RuntimeException exception) {
                    LogTags.send(plugin, LogTag.TRIGGER, Level.WARNING, "trigger.cron_failed",
                            Map.of("trigger", resolvedId), exception);
                }
            });
        } catch (CronParseException exception) {
            return CoreCronSubscription.unavailable("corelib.cron.subscribe.invalid_expression");
        }
        CronEntry entry = new CronEntry(expression, handle);
        synchronized (this) {
            cronEntries.put(resolvedId, entry);
        }
        return new CronHandle(this, resolvedId, entry);
    }

    private synchronized void unsubscribeCron(String triggerId, CronEntry entry) {
        if (cronEntries.get(triggerId) == entry) {
            cronEntries.remove(triggerId);
        }
        entry.handle().cancel();
    }

    public synchronized CoreTriggerSubscription subscribe(Plugin owner, String triggerId,
            boolean cancelable, CoreTriggerHandler handler) {
        CoreTriggerKind kind = CoreTriggerKind.byId(triggerId);
        if (kind == null) {
            return CoreTriggerSubscription.unavailable("corelib.trigger.subscribe.unknown_trigger");
        }
        if (handler == null) {
            return CoreTriggerSubscription.unavailable("corelib.trigger.subscribe.no_handler");
        }
        Entry entry = new Entry(owner, cancelable && kind.cancelable(), handler);
        if (!triggerEnabled(kind.id())) {
            return CoreTriggerSubscription.unavailable("corelib.trigger.subscribe.disabled");
        }
        subscriptions.computeIfAbsent(kind.id(), key -> new ArrayList<>()).add(entry);
        if (!mounted.containsKey(kind.id())) {
            Listener listener = sources.create(kind);
            if (listener != null) {
                plugin.getServer().getPluginManager().registerEvents(listener, plugin);
                mounted.put(kind.id(), listener);
            } else if (kind == CoreTriggerKind.TIMER) {
                sources.startTimer();
                mounted.put(kind.id(), TIMER_MARKER);
            }
        }
        return new Handle(this, kind.id(), entry);
    }

    public synchronized boolean hasSubscribers(String triggerId) {
        List<Entry> entries = subscriptions.get(triggerId);
        return entries != null && !entries.isEmpty();
    }

    public synchronized CoreTriggerSubscription subscribeAction(Plugin owner, String triggerId,
            CoreTriggerHandler handler) {
        if (triggerId == null || triggerId.isBlank() || handler == null) {
            return CoreTriggerSubscription.unavailable("corelib.trigger.subscribe.unknown_trigger");
        }
        String key = triggerId.trim().toLowerCase(Locale.ROOT);
        Entry entry = new Entry(owner, false, handler);
        subscriptions.computeIfAbsent(key, ignored -> new ArrayList<>()).add(entry);
        return new Handle(this, key, entry);
    }

    public synchronized boolean anyCancelable(String triggerId) {
        List<Entry> entries = subscriptions.get(triggerId);
        if (entries == null) {
            return false;
        }
        for (Entry entry : entries) {
            if (entry.cancelable()) {
                return true;
            }
        }
        return false;
    }

    public boolean fire(CoreTriggerKind kind, CoreTriggerHandler.CoreTriggerContext context) {
        List<Entry> entries;
        synchronized (this) {
            List<Entry> live = subscriptions.get(kind.id());
            entries = live == null ? List.of() : List.copyOf(live);
        }
        if (entries.isEmpty()) {
            return false;
        }
        boolean waitForCancel = kind.category() == CoreTriggerCategory.ACTIVE && anyCancelable(kind.id());
        List<CompletableFuture<Boolean>> pending = new ArrayList<>();
        for (Entry entry : entries) {
            if (entry.owner() != null && !entry.owner().isEnabled()) {
                continue;
            }
            try {
                CompletableFuture<Boolean> future = entry.handler().handle(context);
                if (future != null) {
                    pending.add(future);
                }
            } catch (RuntimeException exception) {
                LogTags.send(plugin, LogTag.TRIGGER, Level.WARNING, "trigger.subscriber_failed",
                        Map.of("trigger", kind.id(), "owner", entry.ownerName()), exception);
            }
        }
        if (!waitForCancel || pending.isEmpty()) {
            return false;
        }
        CompletableFuture<Boolean> verdict = CompletableFuture.allOf(pending.toArray(new CompletableFuture[0]))
                .thenApply(ignored -> {
                    for (CompletableFuture<Boolean> future : pending) {
                        if (Boolean.TRUE.equals(future.join())) {
                            return Boolean.TRUE;
                        }
                    }
                    return Boolean.FALSE;
                });
        try {
            return Boolean.TRUE.equals(verdict.get(CANCEL_WAIT_MILLIS, TimeUnit.MILLISECONDS));
        } catch (TimeoutException exception) {
            LogTags.send(plugin, LogTag.TRIGGER, Level.FINE, "trigger.cancel_timeout",
                    Map.of("trigger", kind.id()), exception);
            return false;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException exception) {
            LogTags.send(plugin, LogTag.TRIGGER, Level.WARNING, "trigger.cancel_failed",
                    Map.of("trigger", kind.id()), exception);
            return false;
        }
    }

    public boolean fireAction(String triggerId, CoreTriggerHandler.CoreTriggerContext context) {
        if (triggerId == null || triggerId.isBlank() || context == null) {
            return false;
        }
        String key = triggerId.trim().toLowerCase(Locale.ROOT);
        List<Entry> entries;
        synchronized (this) {
            List<Entry> live = subscriptions.get(key);
            entries = live == null ? List.of() : List.copyOf(live);
        }
        if (entries.isEmpty()) {
            return false;
        }
        for (Entry entry : entries) {
            if (entry.owner() != null && !entry.owner().isEnabled()) {
                continue;
            }
            try {
                entry.handler().handle(context);
            } catch (RuntimeException exception) {
                LogTags.send(plugin, LogTag.TRIGGER, Level.WARNING, "trigger.subscriber_failed",
                        Map.of("trigger", key, "owner", entry.ownerName()), exception);
            }
        }
        return true;
    }

    private synchronized void unsubscribe(String triggerId, Entry entry) {
        List<Entry> entries = subscriptions.get(triggerId);
        if (entries == null) {
            return;
        }
        entries.remove(entry);
        if (entries.isEmpty()) {
            subscriptions.remove(triggerId);
            Listener listener = mounted.remove(triggerId);
            if (listener == TIMER_MARKER) {
                sources.stopTimer();
            } else if (listener != null) {
                HandlerList.unregisterAll(listener);
            }
        }
    }

    public synchronized void close() {
        for (CronEntry entry : cronEntries.values()) {
            entry.handle().cancel();
        }
        cronEntries.clear();
        for (Listener listener : mounted.values()) {
            if (listener == TIMER_MARKER) {
                sources.stopTimer();
            } else {
                HandlerList.unregisterAll(listener);
            }
        }
        mounted.clear();
        subscriptions.clear();
        deathContextEntries.clear();
    }

    private record CronEntry(String expression, CronTaskHandle handle) {
    }

    private record DeathContextEntry(Plugin owner, CoreDeathContextProvider provider) {
    }

    private static final class DeathContextHandle implements CoreDeathContextRegistration {

        private final BuiltinTriggerCenter center;
        private final String ownerName;
        private final DeathContextEntry entry;

        private volatile boolean active = true;

        private DeathContextHandle(BuiltinTriggerCenter center, String ownerName, DeathContextEntry entry) {
            this.center = center;
            this.ownerName = ownerName;
            this.entry = entry;
        }

        @Override
        public boolean successful() {
            return true;
        }

        @Override
        public String reasonKey() {
            return "";
        }

        @Override
        public boolean active() {
            return active;
        }

        @Override
        public void close() {
            if (!active) {
                return;
            }
            active = false;
            center.unregisterDeathContext(ownerName, entry);
        }
    }

    private static final class CronHandle implements CoreCronSubscription {

        private final BuiltinTriggerCenter center;
        private final String triggerId;
        private final CronEntry entry;

        private volatile boolean active = true;

        private CronHandle(BuiltinTriggerCenter center, String triggerId, CronEntry entry) {
            this.center = center;
            this.triggerId = triggerId;
            this.entry = entry;
        }

        @Override
        public boolean successful() {
            return true;
        }

        @Override
        public String expression() {
            return entry.expression();
        }

        @Override
        public String reasonKey() {
            return "";
        }

        @Override
        public boolean active() {
            return active;
        }

        @Override
        public void close() {
            if (!active) {
                return;
            }
            active = false;
            center.unsubscribeCron(triggerId, entry);
        }
    }

    private record Entry(Plugin owner, boolean cancelable, CoreTriggerHandler handler) {

        private String ownerName() {
            return owner == null ? "" : owner.getName();
        }
    }

    private static final class Handle implements CoreTriggerSubscription {

        private final BuiltinTriggerCenter center;
        private final String triggerId;
        private final Entry entry;

        private volatile boolean active = true;

        private Handle(BuiltinTriggerCenter center, String triggerId, Entry entry) {
            this.center = center;
            this.triggerId = triggerId;
            this.entry = entry;
        }

        @Override
        public boolean successful() {
            return true;
        }

        @Override
        public String triggerId() {
            return triggerId;
        }

        @Override
        public String reasonKey() {
            return "";
        }

        @Override
        public boolean active() {
            return active;
        }

        @Override
        public void close() {
            if (!active) {
                return;
            }
            active = false;
            center.unsubscribe(triggerId, entry);
        }
    }
}
