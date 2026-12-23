package emaki.jiuwu.craft.cooking.service;

import java.util.LinkedHashMap;
import java.util.Map;

/** Shared ordering rules for persisted cooking station state. */
final class CookingStateCodecSupport {

    private CookingStateCodecSupport() {
    }

    static Map<Integer, String> sortedSlots(Map<Integer, String> slots) {
        Map<Integer, String> sorted = new LinkedHashMap<>();
        if (slots == null || slots.isEmpty()) {
            return sorted;
        }
        slots.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> sorted.put(entry.getKey(), entry.getValue()));
        return sorted;
    }

    static Map<Integer, Integer> sortedProgress(Map<Integer, Integer> progress) {
        Map<Integer, Integer> sorted = new LinkedHashMap<>();
        if (progress == null || progress.isEmpty()) {
            return sorted;
        }
        progress.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> sorted.put(entry.getKey(), entry.getValue()));
        return sorted;
    }
}
