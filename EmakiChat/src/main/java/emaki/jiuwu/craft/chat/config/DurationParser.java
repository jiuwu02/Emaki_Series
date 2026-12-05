package emaki.jiuwu.craft.chat.config;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DurationParser {

    private static final Pattern SEGMENT = Pattern.compile("(\\d+)([smhd]?)");
    private static final long MINUTE = 60;
    private static final long HOUR = 3600;
    private static final long DAY = 24 * HOUR;

    private DurationParser() {
    }

    public static Optional<Long> parseSeconds(String text) {
        if (text == null) {
            return Optional.empty();
        }
        String trimmed = text.trim().toLowerCase();
        if (trimmed.isEmpty()) {
            return Optional.empty();
        }
        if (trimmed.equals("perm") || trimmed.equals("permanent") || trimmed.equals("forever")) {
            return Optional.of(0L);
        }
        long total = 0;
        boolean matched = false;
        int index = 0;
        while (index < trimmed.length()) {
            Matcher matcher = SEGMENT.matcher(trimmed);
            matcher.region(index, trimmed.length());
            if (!matcher.lookingAt()) {
                return Optional.empty();
            }
            long amount;
            try {
                amount = Long.parseLong(matcher.group(1));
            } catch (NumberFormatException exception) {
                return Optional.empty();
            }
            long multiplier = switch (matcher.group(2)) {
                case "", "s" -> 1;
                case "m" -> MINUTE;
                case "h" -> HOUR;
                case "d" -> DAY;
                default -> 0;
            };
            try {
                total = Math.addExact(total, Math.multiplyExact(amount, multiplier));
            } catch (ArithmeticException exception) {
                return Optional.empty();
            }
            matched = true;
            index = matcher.end();
        }
        return matched && total > 0 ? Optional.of(total) : Optional.empty();
    }

    public static String format(long seconds) {
        if (seconds <= 0) {
            return "perm";
        }
        StringBuilder builder = new StringBuilder();
        long days = seconds / DAY;
        long hours = (seconds % DAY) / HOUR;
        long minutes = (seconds % HOUR) / MINUTE;
        long rest = seconds % MINUTE;
        if (days > 0) {
            builder.append(days).append('d');
        }
        if (hours > 0) {
            builder.append(hours).append('h');
        }
        if (minutes > 0) {
            builder.append(minutes).append('m');
        }
        if (rest > 0 || builder.isEmpty()) {
            builder.append(rest).append('s');
        }
        return builder.toString();
    }
}
