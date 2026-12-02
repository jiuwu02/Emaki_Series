package emaki.jiuwu.craft.team.audit;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.team.log.TeamLogTag;
import emaki.jiuwu.craft.team.config.AppConfig;

public final class AuditService {

    public record Page(List<AuditRecord> records, int page, int totalPages, int count) {
    }

    private final Plugin plugin;
    private final MessageService messages;
    private final Supplier<AppConfig> config;
    private final EmakiScheduling scheduling;
    private final AuditStore store;
    private final Map<UUID, Deque<AuditRecord>> records = new ConcurrentHashMap<>();
    private final Set<UUID> dirty = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean saveScheduled = new AtomicBoolean();

    public AuditService(Plugin plugin, MessageService messages, Supplier<AppConfig> config,
            EmakiScheduling scheduling, AuditStore store) {
        this.plugin = plugin;
        this.messages = messages;
        this.config = config;
        this.scheduling = scheduling;
        this.store = store;
    }

    public void load() {
        for (Map.Entry<UUID, List<AuditRecord>> entry : store.loadAll().entrySet()) {
            Deque<AuditRecord> deque = new ArrayDeque<>();
            for (AuditRecord record : entry.getValue()) {
                deque.addLast(record);
            }
            records.put(entry.getKey(), deque);
        }
    }

    public void record(UUID teamId, UUID operator, String operatorName, String action, String target,
            String detail, String result) {
        if (teamId == null) {
            return;
        }
        AuditRecord record = new AuditRecord(UUID.randomUUID().toString(), teamId, operator,
                operatorName == null ? "" : operatorName, action == null ? "" : action,
                target == null ? "" : target, detail == null ? "" : detail,
                System.currentTimeMillis(), result == null ? "" : result);
        int retain = Math.max(1, config.get().storage().auditRetain());
        Deque<AuditRecord> deque = records.computeIfAbsent(teamId, key -> new ArrayDeque<>());
        synchronized (deque) {
            deque.addLast(record);
            while (deque.size() > retain) {
                deque.removeFirst();
            }
        }
        dirty.add(teamId);
        requestSave();
    }

    public Page query(UUID teamId, String playerFilter, int page, int pageSize) {
        Deque<AuditRecord> deque = records.get(teamId);
        if (deque == null) {
            return new Page(List.of(), 0, 0, 0);
        }
        List<AuditRecord> matched = new ArrayList<>();
        synchronized (deque) {
            for (Iterator<AuditRecord> iterator = deque.descendingIterator(); iterator.hasNext();) {
                AuditRecord record = iterator.next();
                if (matches(record, playerFilter)) {
                    matched.add(record);
                }
            }
        }
        int count = matched.size();
        if (count == 0) {
            return new Page(List.of(), 0, 0, 0);
        }
        int totalPages = (count + pageSize - 1) / pageSize;
        int safePage = Math.max(0, Math.min(page, totalPages - 1));
        int from = safePage * pageSize;
        List<AuditRecord> slice = matched.subList(from, Math.min(from + pageSize, count));
        return new Page(List.copyOf(slice), safePage, totalPages, count);
    }

    public void flush() {
        saveScheduled.set(false);
        if (dirty.isEmpty()) {
            return;
        }
        Set<UUID> pending = Set.copyOf(dirty);
        Map<UUID, List<AuditRecord>> all = new LinkedHashMap<>();
        for (Map.Entry<UUID, Deque<AuditRecord>> entry : records.entrySet()) {
            synchronized (entry.getValue()) {
                all.put(entry.getKey(), List.copyOf(entry.getValue()));
            }
        }
        if (store.saveAll(all, pending)) {
            dirty.removeAll(pending);
        } else {
            messages.warning(TeamLogTag.AUDIT, "console.audit_save_failed", Map.of("team", "*", "error", "flush"));
        }
    }

    private void requestSave() {
        int throttle = config.get().storage().saveThrottleSeconds();
        if (throttle <= 0) {
            scheduling.runAsync(plugin, this::flush);
            return;
        }
        if (saveScheduled.compareAndSet(false, true)) {
            scheduling.runAsyncLater(plugin, this::flush, throttle, TimeUnit.SECONDS);
        }
    }

    private static boolean matches(AuditRecord record, String playerFilter) {
        if (playerFilter == null || playerFilter.isEmpty()) {
            return true;
        }
        if (playerFilter.equalsIgnoreCase(record.operatorName())
                || playerFilter.equalsIgnoreCase(record.target())) {
            return true;
        }
        return record.operator() != null && playerFilter.equalsIgnoreCase(record.operator().toString());
    }
}
