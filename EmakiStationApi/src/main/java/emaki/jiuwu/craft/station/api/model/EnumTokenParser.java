package emaki.jiuwu.craft.station.api.model;

import java.util.Locale;
import java.util.function.Function;

final class EnumTokenParser {

    private EnumTokenParser() {
    }

    static <E extends Enum<E>> E parse(
            String raw,
            E fallback,
            E[] values,
            Function<E, String> tokenProvider) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (E value : values) {
            if (tokenProvider.apply(value).equals(normalized)) {
                return value;
            }
        }
        return fallback;
    }
}
