package emaki.jiuwu.craft.dungeon.world;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class FlowPrefixMigrator {

    public static final String BUNDLED_VERSION = "1.2.0";

    private static final String LEGACY_PREFIX = "mythic:";
    private static final String CURRENT_PREFIX = "mythicmobs:";
    private static final String LEGACY_SOURCE = "mythic";
    private static final String CURRENT_SOURCE = "mythicmobs";
    private static final Set<String> PREFIXED_KEYS = Set.of("id", "target", "mob");
    private static final String SOURCE_KEY = "source";
    private static final String VERSION_KEY = "version";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private FlowPrefixMigrator() {
    }

    public static boolean migrate(File flowFile) throws IOException {
        if (flowFile == null || !flowFile.isFile()) {
            return false;
        }
        String text = Files.readString(flowFile.toPath(), StandardCharsets.UTF_8);
        if (!outdated(topLevelVersion(text))) {
            return false;
        }
        File templateDir = flowFile.getParentFile();
        rewriteStructures(new File(templateDir, "structures"));
        return rewriteFile(flowFile, BUNDLED_VERSION);
    }

    private static void rewriteStructures(File structuresDir) throws IOException {
        File[] files = structuresDir.listFiles((dir, name) -> name.endsWith(".yml"));
        if (files == null) {
            return;
        }
        for (File file : files) {
            rewriteFile(file, null);
        }
    }

    private static boolean rewriteFile(File file, String newVersion) throws IOException {
        String text = Files.readString(file.toPath(), StandardCharsets.UTF_8);
        String separator = text.contains("\r\n") ? "\r\n" : "\n";
        List<String> lines = splitLines(text);
        List<String> rewritten = new ArrayList<>(lines.size());
        boolean versionWritten = false;
        boolean changed = false;
        for (String line : lines) {
            Pair keyPair = keyOf(line);
            if (keyPair != null && VERSION_KEY.equals(keyPair.key) && newVersion != null) {
                rewritten.add(replaceValue(line, keyPair.valueStart, "\"" + newVersion + "\""));
                versionWritten = true;
                changed = true;
                continue;
            }
            String next = rewriteLine(line);
            changed |= !next.equals(line);
            rewritten.add(next);
        }
        List<String> withSources = addMissingSources(lines, rewritten);
        changed |= withSources.size() != rewritten.size();
        rewritten = withSources;
        if (newVersion != null && !versionWritten) {
            rewritten.add(versionInsertIndex(rewritten), "version: \"" + newVersion + "\"");
            changed = true;
        }
        if (!changed) {
            return false;
        }
        File backup = new File(file.getParentFile(),
                file.getName() + ".bak-" + LocalDateTime.now().format(STAMP));
        Files.copy(file.toPath(), backup.toPath());
        try {
            Files.writeString(file.toPath(), join(rewritten, separator), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException exception) {
            Files.copy(backup.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            throw exception;
        }
        return true;
    }

    private static List<String> addMissingSources(List<String> original, List<String> lines) {
        List<String> result = new ArrayList<>(lines.size());
        int index = 0;
        while (index < lines.size()) {
            String line = lines.get(index);
            int itemIndent = listItemIndent(line);
            if (itemIndent < 0 || !isMobsListParent(lines, index, itemIndent)) {
                result.add(line);
                index++;
                continue;
            }
            int end = index + 1;
            while (end < lines.size()) {
                String candidate = lines.get(end);
                if (!isBlankOrComment(candidate) && leadingSpaces(candidate) <= itemIndent) {
                    break;
                }
                end++;
            }
            boolean hasSource = false;
            boolean legacyMythic = false;
            int idIndex = -1;
            for (int cursor = index; cursor < end; cursor++) {
                Pair pair = keyOf(lines.get(cursor));
                if (pair == null) {
                    continue;
                }
                if (SOURCE_KEY.equals(pair.key)) {
                    hasSource = true;
                } else if ("id".equals(pair.key)) {
                    idIndex = cursor;
                    Pair originalPair = keyOf(original.get(cursor));
                    String originalValue = originalPair == null ? "" : valueText(original.get(cursor), originalPair);
                    String normalizedValue = unquote(originalValue);
                    legacyMythic = normalizedValue.startsWith(LEGACY_PREFIX)
                            || normalizedValue.startsWith(CURRENT_PREFIX);
                }
            }
            for (int cursor = index; cursor < end; cursor++) {
                result.add(lines.get(cursor));
                if (cursor == idIndex && legacyMythic && !hasSource) {
                    int indent = keyIndent(lines.get(cursor));
                    result.add(" ".repeat(indent) + "source: " + CURRENT_SOURCE);
                }
            }
            index = end;
        }
        return result;
    }

    private static int listItemIndent(String line) {
        String trimmed = line.trim();
        if (!trimmed.startsWith("-") || trimmed.startsWith("---")) {
            return -1;
        }
        if (trimmed.length() > 1 && !Character.isWhitespace(trimmed.charAt(1))) {
            return -1;
        }
        return leadingSpaces(line);
    }

    private static boolean isMobsListParent(List<String> lines, int index, int itemIndent) {
        for (int cursor = index - 1; cursor >= 0; cursor--) {
            String candidate = lines.get(cursor);
            if (isBlankOrComment(candidate) || leadingSpaces(candidate) >= itemIndent) {
                continue;
            }
            Pair pair = keyOf(candidate);
            return pair != null && "mobs".equals(pair.key);
        }
        return false;
    }

    private static boolean isBlankOrComment(String line) {
        String trimmed = line.trim();
        return trimmed.isEmpty() || trimmed.startsWith("#");
    }

    private static int keyIndent(String line) {
        int indent = leadingSpaces(line);
        int cursor = indent;
        if (cursor < line.length() && line.charAt(cursor) == '-') {
            cursor++;
            while (cursor < line.length() && isSpace(line.charAt(cursor))) {
                cursor++;
            }
        }
        return cursor;
    }

    private static String valueText(String line, Pair pair) {
        int codeEnd = codeEnd(line);
        if (pair.valueStart >= codeEnd) {
            return "";
        }
        return line.substring(pair.valueStart, codeEnd).trim();
    }

    private static List<String> splitLines(String text) {
        List<String> lines = new ArrayList<>();
        for (String line : text.split("\n", -1)) {
            lines.add(line.endsWith("\r") ? line.substring(0, line.length() - 1) : line);
        }
        return lines;
    }

    private static String join(List<String> lines, String separator) {
        return String.join(separator, lines);
    }

    private static int versionInsertIndex(List<String> lines) {
        int index = 0;
        while (index < lines.size()) {
            String trimmed = lines.get(index).trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("---")
                    || trimmed.startsWith("...")) {
                index++;
                continue;
            }
            break;
        }
        return index;
    }

    private static String topLevelVersion(String text) {
        for (String line : splitLines(text)) {
            Pair pair = keyOf(line);
            if (pair == null || !VERSION_KEY.equals(pair.key)) {
                continue;
            }
            if (leadingSpaces(line) != 0) {
                continue;
            }
            return unquote(line.substring(pair.valueStart).trim());
        }
        return "";
    }

    private static boolean outdated(String runtime) {
        String normalized = runtime == null ? "" : runtime.trim();
        String[] runtimeParts = normalized.isEmpty() ? new String[0] : normalized.split("\\.");
        String[] bundledParts = BUNDLED_VERSION.split("\\.");
        for (int index = 0; index < Math.max(runtimeParts.length, bundledParts.length); index++) {
            int left = segment(runtimeParts, index);
            int right = segment(bundledParts, index);
            if (left != right) {
                return left < right;
            }
        }
        return false;
    }

    private static int segment(String[] parts, int index) {
        if (index >= parts.length) {
            return 0;
        }
        try {
            return Integer.parseInt(parts[index].trim());
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    private static String rewriteLine(String line) {
        int codeEnd = codeEnd(line);
        if (codeEnd <= 0) {
            return line;
        }
        String code = line.substring(0, codeEnd);
        String tail = line.substring(codeEnd);
        Pair pair = keyOf(code);
        if (pair == null) {
            return line;
        }
        String value = code.substring(pair.valueStart);
        String rewritten = value;
        if (SOURCE_KEY.equals(pair.key)) {
            rewritten = replaceSourceToken(value);
        } else if (PREFIXED_KEYS.contains(pair.key)) {
            rewritten = replacePrefix(value);
        }
        if (rewritten.equals(value)) {
            return line;
        }
        return code.substring(0, pair.valueStart) + rewritten + tail;
    }

    private static String replaceValue(String line, int valueStart, String newValue) {
        int codeEnd = codeEnd(line);
        if (codeEnd < valueStart) {
            codeEnd = line.length();
        }
        return line.substring(0, valueStart) + newValue + line.substring(codeEnd);
    }

    private static String replacePrefix(String value) {
        StringBuilder builder = new StringBuilder(value.length());
        int cursor = 0;
        while (true) {
            int index = value.indexOf(LEGACY_PREFIX, cursor);
            if (index < 0) {
                builder.append(value, cursor, value.length());
                break;
            }
            builder.append(value, cursor, index);
            builder.append(isBoundary(value, index) ? CURRENT_PREFIX : LEGACY_PREFIX);
            cursor = index + LEGACY_PREFIX.length();
        }
        return builder.toString();
    }

    private static String replaceSourceToken(String value) {
        int index = value.indexOf(LEGACY_SOURCE);
        if (index < 0) {
            return value;
        }
        int end = index + LEGACY_SOURCE.length();
        if (!isBoundary(value, index) || !isTokenEnd(value, end)) {
            return value;
        }
        return value.substring(0, index) + CURRENT_SOURCE + value.substring(end);
    }

    private static boolean isBoundary(String value, int index) {
        return index == 0 || isQuote(value.charAt(index - 1)) || isSpace(value.charAt(index - 1));
    }

    private static boolean isTokenEnd(String value, int index) {
        return index >= value.length() || isQuote(value.charAt(index)) || isSpace(value.charAt(index));
    }

    private static boolean isQuote(char c) {
        return c == '"' || c == '\'';
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t';
    }

    private static int codeEnd(String line) {
        boolean inSingle = false;
        boolean inDouble = false;
        for (int index = 0; index < line.length(); index++) {
            char current = line.charAt(index);
            if (inSingle) {
                if (current == '\'') {
                    inSingle = false;
                }
                continue;
            }
            if (inDouble) {
                if (current == '\\') {
                    index++;
                } else if (current == '"') {
                    inDouble = false;
                }
                continue;
            }
            if (current == '\'') {
                inSingle = true;
            } else if (current == '"') {
                inDouble = true;
            } else if (current == '#' && (index == 0 || isSpace(line.charAt(index - 1)))) {
                return index;
            }
        }
        return line.length();
    }

    private static final class Pair {

        private final String key;
        private final int valueStart;

        Pair(String key, int valueStart) {
            this.key = key;
            this.valueStart = valueStart;
        }
    }

    private static Pair keyOf(String line) {
        int codeEnd = codeEnd(line);
        if (codeEnd <= 0) {
            return null;
        }
        String code = line.substring(0, codeEnd);
        int cursor = 0;
        while (cursor < code.length() && isSpace(code.charAt(cursor))) {
            cursor++;
        }
        if (cursor < code.length() && code.charAt(cursor) == '-') {
            cursor++;
            while (cursor < code.length() && isSpace(code.charAt(cursor))) {
                cursor++;
            }
        }
        boolean inSingle = false;
        boolean inDouble = false;
        int depth = 0;
        for (int index = cursor; index < code.length(); index++) {
            char current = code.charAt(index);
            if (inSingle) {
                if (current == '\'') {
                    inSingle = false;
                }
                continue;
            }
            if (inDouble) {
                if (current == '\\') {
                    index++;
                } else if (current == '"') {
                    inDouble = false;
                }
                continue;
            }
            if (current == '\'') {
                inSingle = true;
            } else if (current == '"') {
                inDouble = true;
            } else if (current == '[' || current == '{') {
                depth++;
            } else if (current == ']' || current == '}') {
                depth--;
            } else if (current == ':' && depth == 0
                    && (index + 1 >= code.length() || code.charAt(index + 1) == ' ')) {
                String key = unquote(code.substring(cursor, index).trim());
                int valueStart = index + 1;
                while (valueStart < code.length() && isSpace(code.charAt(valueStart))) {
                    valueStart++;
                }
                return new Pair(key, valueStart);
            }
        }
        return null;
    }

    private static String unquote(String key) {
        if (key.length() >= 2 && key.startsWith("\"") && key.endsWith("\"")) {
            return key.substring(1, key.length() - 1);
        }
        if (key.length() >= 2 && key.startsWith("'") && key.endsWith("'")) {
            return key.substring(1, key.length() - 1);
        }
        return key;
    }

    private static int leadingSpaces(String line) {
        int count = 0;
        while (count < line.length() && line.charAt(count) == ' ') {
            count++;
        }
        return count;
    }
}
