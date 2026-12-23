package emaki.jiuwu.craft.corelib.api.service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import emaki.jiuwu.craft.corelib.api.diagnostics.CoreDiagnosticMessages;
import emaki.jiuwu.craft.corelib.api.diagnostics.CoreDiagnosticRegistration;
import emaki.jiuwu.craft.corelib.api.text.Texts;

public final class DiagnosticMessageRegistry {

    private static final DiagnosticMessageRegistry SHARED = new DiagnosticMessageRegistry();

    private static final ThreadLocal<Boolean> RESOLVING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private final List<Entry> entries = new CopyOnWriteArrayList<>();

    private DiagnosticMessageRegistry() {
    }

    public static @NotNull DiagnosticMessageRegistry shared() {
        return SHARED;
    }

    public @NotNull CoreDiagnosticRegistration register(@Nullable Plugin owner, @Nullable CoreDiagnosticMessages messages) {
        if (messages == null) {
            return CoreDiagnosticRegistration.unavailable("diagnostic.register.blank_messages");
        }
        Entry entry = new Entry(owner, messages);
        entries.add(entry);
        return new Handle(entry);
    }

    public @Nullable String resolve(@NotNull String key, @Nullable Map<String, ?> replacements) {
        if (Boolean.TRUE.equals(RESOLVING.get())) {
            return null;
        }
        RESOLVING.set(Boolean.TRUE);
        try {
            for (Entry entry : entries) {
                String value = entry.messages().resolve(key, replacements);
                if (!Texts.isBlank(value) && !key.equals(value)) {
                    return value;
                }
            }
            return null;
        } finally {
            RESOLVING.set(Boolean.FALSE);
        }
    }

    public int revokeAll(@Nullable Plugin owner) {
        if (owner == null) {
            return 0;
        }
        int removed = 0;
        for (Entry entry : entries) {
            if (entry.owner() == owner && entries.remove(entry)) {
                removed++;
            }
        }
        return removed;
    }

    private static final class Entry {

        private final Plugin owner;
        private final CoreDiagnosticMessages messages;

        private Entry(Plugin owner, CoreDiagnosticMessages messages) {
            this.owner = owner;
            this.messages = messages;
        }

        private Plugin owner() {
            return owner;
        }

        private CoreDiagnosticMessages messages() {
            return messages;
        }
    }

    private final class Handle implements CoreDiagnosticRegistration {

        private final Entry entry;
        private volatile boolean active = true;

        private Handle(Entry entry) {
            this.entry = entry;
        }

        @Override
        public boolean successful() {
            return true;
        }

        @Override
        public @NotNull String reasonKey() {
            return "";
        }

        @Override
        public boolean active() {
            return active && entries.contains(entry);
        }

        @Override
        public void close() {
            if (active) {
                active = false;
                entries.remove(entry);
            }
        }
    }
}