package emaki.jiuwu.craft.team.domain;

import java.util.Locale;
import java.util.regex.Pattern;

public final class NameRules {

    private static final Pattern MINI_MESSAGE_TAG = Pattern.compile("<[^<>]*>");
    private static final Pattern LEGACY_COLOR = Pattern.compile("(?i)\u00a7[0-9A-FK-ORX]");
    private static final Pattern CHARSET = Pattern.compile("[A-Za-z0-9_]+");

    private NameRules() {
    }

    public static String stripMarkup(String raw) {
        if (raw == null) {
            return "";
        }
        String text = MINI_MESSAGE_TAG.matcher(raw).replaceAll("");
        return LEGACY_COLOR.matcher(text).replaceAll("");
    }

    public static boolean isCharsetValid(String raw) {
        return CHARSET.matcher(stripMarkup(raw)).matches();
    }

    public static boolean isLengthValid(String raw, int minLength, int maxLength) {
        int length = stripMarkup(raw).length();
        return length >= minLength && length <= maxLength;
    }

    public static String normalize(String raw) {
        return stripMarkup(raw).toLowerCase(Locale.ROOT);
    }
}
