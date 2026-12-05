package emaki.jiuwu.craft.corelib.yaml;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.corelib.EmakiCoreLibPlugin;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.async.AsyncTaskScheduler;
import emaki.jiuwu.craft.corelib.text.LogMessages;
import emaki.jiuwu.craft.corelib.text.LogMessagesProvider;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.yaml.MapYamlSection;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.corelib.log.LogTags;

public abstract class YamlDirectoryLoader<T> {

    protected final JavaPlugin plugin;
    protected final Object stateLock = new Object();
    protected Map<String, T> items = new LinkedHashMap<>();
    protected Map<String, LoadedYamlEntry<T>> loadedEntries = new LinkedHashMap<>();
    protected final List<String> issues = new ArrayList<>();
    protected boolean loaded;

    protected YamlDirectoryLoader(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public final int load() {
        synchronized (stateLock) {
            issues.clear();
            File directory = new File(plugin.getDataFolder(), directoryName());
            if (!directory.exists()) {
                try {
                    YamlFiles.ensureDirectory(directory.toPath());
                } catch (IOException exception) {
                    onDirectoryCreateFailed(directory);
                }
            }
            if (!directory.isDirectory()) {
                loaded = false;
                return items.size();
            }
            List<File> files = collectYamlFiles(directory);
            if (files.isEmpty()) {
                items = new LinkedHashMap<>();
                loadedEntries = new LinkedHashMap<>();
                loaded = true;
                return 0;
            }
            try {
                beforeFilesLoaded(directory, List.copyOf(files));
            } catch (RuntimeException exception) {
                onPreparationFailure(directory, exception);
                loaded = false;
                return items.size();
            }
            Map<String, T> candidateItems = new LinkedHashMap<>();
            Map<String, LoadedYamlEntry<T>> candidateEntries = new LinkedHashMap<>();
            int failedFiles = 0;
            for (File file : files) {
                try {
                    YamlSection configuration = YamlFiles.load(file);
                    T value = parse(file, configuration);
                    if (value == null) {
                        continue;
                    }
                    String id = idOf(value);
                    if (Texts.isBlank(id)) {
                        onBlankId(file);
                        continue;
                    }
                    if (candidateItems.containsKey(id)) {
                        onDuplicateId(file, id);
                        continue;
                    }
                    candidateItems.put(id, value);
                    candidateEntries.put(id, new LoadedYamlEntry<>(id, file, cloneConfiguration(configuration), value));
                } catch (Exception exception) {
                    failedFiles++;
                    onLoadFailure(file, exception);
                }
            }
            if (candidateItems.isEmpty() && failedFiles > 0) {
                loaded = false;
                return items.size();
            }
            items = candidateItems;
            loadedEntries = candidateEntries;
            loaded = true;
            return items.size();
        }
    }

    protected final <D> void loadFromCandidateDocuments(
            List<D> documents, CandidateDocumentAdapter<D> adapter) {
        synchronized (stateLock) {
            items.clear();
            loadedEntries.clear();
            loaded = false;
            adapter.beforeLoad(documents);
            if (documents != null) {
                for (D document : documents) {
                    File file = document == null ? null : adapter.fileOf(document);
                    if (file == null) {
                        continue;
                    }
                    adapter.onCandidate(file);
                    Exception failure = adapter.failureOf(document);
                    if (failure != null) {
                        onLoadFailure(file, failure);
                        adapter.onLoadFailureIssue(file, failure);
                        continue;
                    }
                    try {
                        String content = adapter.contentOf(document);
                        YamlSection configuration = content == null
                                ? new MapYamlSection()
                                : YamlFiles.load(content);
                        T value = parse(file, configuration);
                        if (value == null) {
                            adapter.onInvalidConfig(file);
                            continue;
                        }
                        String id = idOf(value);
                        if (Texts.isBlank(id)) {
                            onBlankId(file);
                            adapter.onBlankIdIssue(file);
                            continue;
                        }
                        if (items.containsKey(id)) {
                            onDuplicateId(file, id);
                            adapter.onDuplicateIdIssue(file, id);
                            continue;
                        }
                        items.put(id, value);
                        loadedEntries.put(id, new LoadedYamlEntry<>(id, file, configuration, value));
                    } catch (Exception exception) {
                        onLoadFailure(file, exception);
                        adapter.onLoadFailureIssue(file, exception);
                    }
                }
            }
            loaded = true;
        }
    }

    public final CompletableFuture<Integer> loadAsync() {
        AsyncTaskScheduler scheduler = resolveScheduler();
        if (scheduler == null) {
            return CompletableFuture.completedFuture(load());
        }
        return scheduler.supplyAsync("yaml-loader-" + directoryName(), this::load);
    }

    public final T get(String id) {
        synchronized (stateLock) {
            return items.get(id);
        }
    }

    public final Map<String, T> all() {
        synchronized (stateLock) {
            return Map.copyOf(items);
        }
    }

    public final List<String> issues() {
        synchronized (stateLock) {
            return List.copyOf(issues);
        }
    }

    public final LoadedYamlEntry<T> entry(String id) {
        synchronized (stateLock) {
            return Texts.isBlank(id) ? null : loadedEntries.get(id);
        }
    }

    public final Map<String, LoadedYamlEntry<T>> entries() {
        synchronized (stateLock) {
            return Map.copyOf(loadedEntries);
        }
    }

    public final boolean loaded() {
        synchronized (stateLock) {
            return loaded;
        }
    }

    protected void onDirectoryCreateFailed(File directory) {
        issue("loader.directory_create_failed", Map.of("type", typeName(), "path", directory.getPath()));
    }

    protected void onBlankId(File file) {
        issue("loader.invalid_blank_id", Map.of("type", typeName(), "file", file.getName()));
    }

    protected void onDuplicateId(File file, String id) {
        issue("loader.duplicate_id", Map.of("type", typeName(), "file", file.getName(), "id", id));
    }

    protected void onLoadFailure(File file, Exception exception) {
        issue("loader.load_failed", Map.of(
                "type", typeName(),
                "file", file.getName(),
                "error", Texts.toStringSafe(exception.getMessage())
        ));
    }

    protected void beforeFilesLoaded(File directory, List<File> files) {
    }

    protected void onPreparationFailure(File directory, RuntimeException exception) {
        LogTags.send(plugin, LogTag.LOADER, Level.WARNING, "loader.prepare_failed",
                Map.of("type", typeName(), "path", directory.getPath(),
                        "error", Texts.toStringSafe(exception.getMessage())));
    }

    protected abstract String directoryName();

    protected abstract String typeName();

    protected abstract T parse(File file, YamlSection configuration);

    protected abstract String idOf(T value);

    protected final String localized(String key) {
        return localized(key, Map.of());
    }

    protected final String localized(String key, Map<String, ?> replacements) {
        Map<String, ?> safeReplacements = replacements == null ? Map.of() : replacements;
        LogMessages messages = messages();
        if (messages != null) {
            String rendered = messages.message(key, safeReplacements);
            if (!Texts.isBlank(rendered) && !key.equals(rendered.trim())) {
                return rendered;
            }
        }
        return fallbackMessage(key, safeReplacements);
    }

    protected final void issue(String key, Map<String, ?> replacements) {
        Map<String, ?> safeReplacements = replacements == null ? Map.of() : replacements;
        issues.add(localized(key, safeReplacements));
        LogMessages messages = messages();
        if (messages != null) {
            messages.warning(LogTag.LOADER, key, safeReplacements);
        }
    }

    private String fallbackMessage(String key, Map<String, ?> replacements) {
        String safeKey = Texts.toStringSafe(key);
        int separator = safeKey.lastIndexOf('.');
        String token = (separator < 0 ? safeKey : safeKey.substring(separator + 1)).replace('_', ' ').trim();
        String label = Texts.isBlank(token)
                ? "配置加载器问题"
                : Character.toUpperCase(token.charAt(0)) + token.substring(1);
        if (replacements == null || replacements.isEmpty()) {
            return label;
        }
        StringBuilder builder = new StringBuilder(label).append(": ");
        boolean first = true;
        for (Map.Entry<String, ?> entry : replacements.entrySet()) {
            if (!first) {
                builder.append(", ");
            }
            builder.append(entry.getKey()).append('=').append(Texts.toStringSafe(entry.getValue()));
            first = false;
        }
        return builder.toString();
    }

    private LogMessages messages() {
        if (plugin instanceof LogMessagesProvider provider) {
            return provider.messageService();
        }
        return null;
    }

    private AsyncTaskScheduler resolveScheduler() {
        return EmakiCoreLibApi.requireService(EmakiCoreLibPlugin.class).asyncTaskScheduler();
    }

    private YamlSection cloneConfiguration(YamlSection configuration) {
        return configuration == null ? new MapYamlSection() : configuration.copy();
    }

    public static List<File> collectYamlFiles(File directory) {
        List<File> files = new ArrayList<>();
        collectYamlFiles(directory, files);
        files.sort((left, right) -> left.getPath().compareToIgnoreCase(right.getPath()));
        return files;
    }

    private static void collectYamlFiles(File directory, List<File> sink) {
        if (directory == null || sink == null || !directory.exists()) {
            return;
        }
        File[] entries = directory.listFiles();
        if (entries == null) {
            return;
        }
        for (File entry : entries) {
            if (entry == null) {
                continue;
            }
            if (entry.isDirectory()) {
                collectYamlFiles(entry, sink);
                continue;
            }
            String name = entry.getName().toLowerCase(Locale.ROOT);
            if (name.endsWith(".yml") || name.endsWith(".yaml")) {
                sink.add(entry);
            }
        }
    }

    public record LoadedYamlEntry<T>(String id, File file, YamlSection configuration, T value) {

    }

    public interface CandidateDocumentAdapter<D> {
        File fileOf(D document);

        String contentOf(D document);

        Exception failureOf(D document);

        default void beforeLoad(List<D> documents) {
        }

        default void onCandidate(File file) {
        }

        default void onInvalidConfig(File file) {
        }

        default void onBlankIdIssue(File file) {
        }

        default void onDuplicateIdIssue(File file, String id) {
        }

        default void onLoadFailureIssue(File file, Exception exception) {
        }
    }
}
