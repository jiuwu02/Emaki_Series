package emaki.jiuwu.craft.chat.config;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 时长文本解析: 支持 {@code 30s} / {@code 10m} / {@code 2h} / {@code 1d} / {@code 1d2h3m4s}
 * 多段拼接与纯数字 (按秒计), 以及 {@code perm} / {@code permanent} / {@code forever} (永久)。
 *
 * <p>返回值约定: 秒数 {@code 0} 表示永久, 大于 0 表示相对时长; 无法识别返回
 * {@link Optional#empty()}。纯数字 {@code 0} 与负数视为非法, 不与「永久」混用。</p>
 */
public final class DurationParser {

    private static final Pattern SEGMENT = Pattern.compile("(\\d+)([smhd]?)");
    private static final long MINUTE = 60;
    private static final long HOUR = 3600;
    private static final long DAY = 24 * HOUR;

    private DurationParser() {
    }

    /**
     * 解析时长文本为秒数。
     *
     * @param text 时长文本, 如 {@code 1d2h} 或 {@code perm}
     * @return 永久为 {@code 0}, 相对时长为正秒数; 非法或空白返回 {@link Optional#empty()}
     */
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

    /** 把秒数渲染回简短文本 ({@code 1d2h3m4s}); 永久渲染为 {@code perm}。 */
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
