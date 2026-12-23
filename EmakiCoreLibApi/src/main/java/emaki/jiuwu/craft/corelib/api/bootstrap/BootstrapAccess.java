package emaki.jiuwu.craft.corelib.api.bootstrap;

import java.util.List;

/** Public bootstrap lifecycle contract for module resource safety. */
public interface BootstrapAccess {

    boolean bootstrap();

    BootstrapResult bootstrapResult();

    record BootstrapResult(boolean success, List<String> criticalFailures, List<String> degradations) {

        public BootstrapResult {
            criticalFailures = criticalFailures == null ? List.of() : List.copyOf(criticalFailures);
            degradations = degradations == null ? List.of() : List.copyOf(degradations);
            success = success && criticalFailures.isEmpty();
        }
    }
}
