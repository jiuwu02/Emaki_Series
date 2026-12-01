package emaki.jiuwu.craft.corelib.api.diagnostics;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Owner-scoped diagnostic message registration; close it on disable. */
public interface CoreDiagnosticRegistration extends AutoCloseable {

    /** {@return whether the registration succeeded} */
    boolean successful();

    /** {@return a stable language key describing why registration failed, or an empty string} */
    @NotNull
    String reasonKey();

    /** {@return whether this handle still holds a live registration} */
    boolean active();

    /** Revokes this registration. Idempotent. */
    @Override
    void close();

    /**
     * Creates a failed handle, used when EmakiCoreLib is absent or rejects the input.
     *
     * @param reasonKey stable language key
     * @return an inactive handle
     */
    static @NotNull CoreDiagnosticRegistration unavailable(@Nullable String reasonKey) {
        String resolvedReason = reasonKey == null || reasonKey.isBlank() ? "corelib_unavailable" : reasonKey;
        return new CoreDiagnosticRegistration() {

            @Override
            public boolean successful() {
                return false;
            }

            @Override
            public @NotNull String reasonKey() {
                return resolvedReason;
            }

            @Override
            public boolean active() {
                return false;
            }

            @Override
            public void close() {
                // no-op
            }
        };
    }
}
