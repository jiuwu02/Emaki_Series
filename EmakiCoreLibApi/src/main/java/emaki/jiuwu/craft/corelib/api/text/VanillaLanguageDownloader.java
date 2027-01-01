package emaki.jiuwu.craft.corelib.api.text;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.log.LogTags;

public final class VanillaLanguageDownloader {

    private static final String VERSION_MANIFEST_URL =
            "https://launchermeta.mojang.com/mc/game/version_manifest_v2.json";
    private static final String RESOURCE_BASE_URL =
            "https://resources.download.minecraft.net/";
    private static final String USER_AGENT = "EmakiCoreLib-LanguageDownloader";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final long DOWNLOAD_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(25);
    private static final int MAX_RESPONSE_BYTES = 8 * 1024 * 1024;

    private final Logger logger;
    private final Path cacheDirectory;

    public VanillaLanguageDownloader(Logger logger, Path cacheDirectory) {
        this.logger = logger;
        this.cacheDirectory = cacheDirectory;
    }

    public Map<String, String> load(String minecraftVersion, String locale) {
        String safeLocale = locale == null ? "" : locale.trim().toLowerCase(Locale.ROOT);
        if (safeLocale.isEmpty()) {
            return Map.of();
        }
        Path cacheFile = cacheDirectory.resolve(safeLocale + "-" + sanitize(minecraftVersion) + ".json");
        Map<String, String> cached = readCache(cacheFile);
        if (!cached.isEmpty()) {
            return cached;
        }
        String body;
        try (Download download = new Download()) {
            body = downloadLanguageFile(download, minecraftVersion, safeLocale);
        }
        if (body == null) {
            return Map.of();
        }
        Map<String, String> parsed = parseLanguageJson(body);
        if (parsed.isEmpty()) {
            return Map.of();
        }
        writeCache(cacheFile, body);
        return parsed;
    }

    private Map<String, String> readCache(Path cacheFile) {
        if (!Files.isRegularFile(cacheFile)) {
            return Map.of();
        }
        try {
            String body = Files.readString(cacheFile, StandardCharsets.UTF_8);
            Map<String, String> parsed = parseLanguageJson(body);
            if (parsed.isEmpty()) {
                Files.deleteIfExists(cacheFile);
            }
            return parsed;
        } catch (IOException | RuntimeException exception) {
            LogTags.send(logger, LogTag.TEXT, Level.FINE, "text.cache_unreadable", Map.of("error", exception.getMessage()));
            return Map.of();
        }
    }

    private void writeCache(Path cacheFile, String body) {
        try {
            Files.createDirectories(cacheFile.getParent());
            Files.writeString(cacheFile, body, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            LogTags.send(logger, LogTag.TEXT, Level.FINE, "text.cache_write_failed", Map.of("error", exception.getMessage()));
        }
    }

    private String downloadLanguageFile(Download download, String minecraftVersion, String locale) {
        String versionUrl = resolveVersionUrl(download, minecraftVersion);
        if (versionUrl == null) {
            return null;
        }
        String assetIndexUrl = readStringPath(download, versionUrl, "assetIndex", "url");
        if (assetIndexUrl == null) {
            LogTags.send(logger, LogTag.TEXT, Level.FINE, "text.missing_asset_index_url");
            return null;
        }
        String hash = resolveObjectHash(download, assetIndexUrl, "minecraft/lang/" + locale + ".json");
        if (hash == null) {
            LogTags.send(logger, LogTag.TEXT, Level.FINE, "text.language_not_in_index", Map.of("lang", locale));
            return null;
        }
        return download.fetch(RESOURCE_BASE_URL + hash.substring(0, 2) + "/" + hash);
    }

    private String resolveVersionUrl(Download download, String minecraftVersion) {
        String manifest = download.fetch(VERSION_MANIFEST_URL);
        if (manifest == null) {
            return null;
        }
        try {
            JsonObject root = JsonParser.parseString(manifest).getAsJsonObject();
            var versions = root.getAsJsonArray("versions");
            if (versions == null) {
                return null;
            }
            String requested = minecraftVersion == null ? "" : minecraftVersion.trim();
            String prefix = minorPrefix(requested);
            String prefixMatch = null;
            for (JsonElement element : versions) {
                JsonObject entry = element.getAsJsonObject();
                String id = optionalString(entry, "id");
                String url = optionalString(entry, "url");
                if (id == null || url == null) {
                    continue;
                }
                if (id.equals(requested)) {
                    return url;
                }
                boolean release = "release".equals(optionalString(entry, "type"));

                if (prefixMatch == null && release && !prefix.isEmpty() && id.startsWith(prefix)) {
                    prefixMatch = url;
                }
            }
            if (prefixMatch != null) {
                return prefixMatch;
            }
            JsonObject latest = root.getAsJsonObject("latest");
            String latestRelease = latest == null ? null : optionalString(latest, "release");
            if (latestRelease == null) {
                return null;
            }
            for (JsonElement element : versions) {
                JsonObject entry = element.getAsJsonObject();
                if (latestRelease.equals(optionalString(entry, "id"))) {
                    return optionalString(entry, "url");
                }
            }
            return null;
        } catch (RuntimeException exception) {
            LogTags.send(logger, LogTag.TEXT, Level.FINE, "text.version_manifest_read_failed", Map.of("error", exception.getMessage()));
            return null;
        }
    }

    private String resolveObjectHash(Download download, String assetIndexUrl, String objectPath) {
        String index = download.fetch(assetIndexUrl);
        if (index == null) {
            return null;
        }
        try {
            JsonObject objects = JsonParser.parseString(index).getAsJsonObject().getAsJsonObject("objects");
            if (objects == null) {
                return null;
            }
            JsonObject entry = objects.getAsJsonObject(objectPath);
            String hash = entry == null ? null : optionalString(entry, "hash");
            return hash != null && hash.length() >= 2 ? hash : null;
        } catch (RuntimeException exception) {
            LogTags.send(logger, LogTag.TEXT, Level.FINE, "text.asset_index_read_failed", Map.of("error", exception.getMessage()));
            return null;
        }
    }

    private String readStringPath(Download download, String url, String objectName, String field) {
        String body = download.fetch(url);
        if (body == null) {
            return null;
        }
        try {
            JsonObject nested = JsonParser.parseString(body).getAsJsonObject().getAsJsonObject(objectName);
            return nested == null ? null : optionalString(nested, field);
        } catch (RuntimeException exception) {
            LogTags.send(logger, LogTag.TEXT, Level.FINE, "text.metadata_field_read_failed", Map.of("object", objectName, "field", field, "error", exception.getMessage()));
            return null;
        }
    }

    private Map<String, String> parseLanguageJson(String body) {
        try {
            JsonObject root = JsonParser.parseString(body).getAsJsonObject();
            Map<String, String> table = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
                JsonElement value = entry.getValue();
                if (value != null && value.isJsonPrimitive()) {
                    table.put(entry.getKey(), value.getAsString());
                }
            }
            return table;
        } catch (RuntimeException exception) {
            LogTags.send(logger, LogTag.TEXT, Level.FINE, "text.language_file_not_flat_json", Map.of("error", exception.getMessage()));
            return Map.of();
        }
    }

    private final class Download implements AutoCloseable {
        private final long deadline = System.nanoTime() + DOWNLOAD_TIMEOUT_NANOS;
        private HttpClient client;

        private String fetch(String url) {
            if (Thread.currentThread().isInterrupted()) {
                return null;
            }
            try {
                if (client == null) {
                    client = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT)
                            .followRedirects(HttpClient.Redirect.NORMAL).build();
                }
                HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                        .header("User-Agent", USER_AGENT)
                        .timeout(Duration.ofNanos(remaining())).build();
                var pending = client.sendAsync(request,
                        BodyHandlers.limiting(BodyHandlers.ofString(StandardCharsets.UTF_8), MAX_RESPONSE_BYTES));
                try {
                    HttpResponse<String> response = pending.get(remaining(), TimeUnit.NANOSECONDS);
                    if (response.statusCode() != 200) {
                        LogTags.send(logger, LogTag.TEXT, Level.FINE, "text.download_http_error",
                                Map.of("code", response.statusCode(), "url", url));
                        return null;
                    }
                    return response.body();
                } finally {
                    if (!pending.isDone()) {
                        pending.cancel(true);
                    }
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                return null;
            } catch (ExecutionException | TimeoutException | RuntimeException exception) {
                LogTags.send(logger, LogTag.TEXT, Level.FINE, "text.download_failed",
                        Map.of("url", url, "error", exception.toString()));
                return null;
            }
        }

        private long remaining() throws InterruptedException, TimeoutException {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedException();
            }
            long nanos = deadline - System.nanoTime();
            if (nanos <= 0) {
                throw new TimeoutException();
            }
            return nanos;
        }

        @Override
        public void close() {
            if (client != null) {
                client.shutdownNow();
            }
        }
    }

    private static String minorPrefix(String version) {
        if (version == null || version.isBlank()) {
            return "";
        }
        int first = version.indexOf('.');
        if (first < 0) {
            return "";
        }
        int second = version.indexOf('.', first + 1);
        return second < 0 ? version + "." : version.substring(0, second + 1);
    }

    private static String optionalString(JsonObject object, String field) {
        JsonElement element = object == null ? null : object.get(field);
        return element == null || !element.isJsonPrimitive() ? null : element.getAsString();
    }

    private static String sanitize(String version) {
        return version == null || version.isBlank()
                ? "unknown"
                : version.replaceAll("[^A-Za-z0-9._-]", "_");
    }
}
