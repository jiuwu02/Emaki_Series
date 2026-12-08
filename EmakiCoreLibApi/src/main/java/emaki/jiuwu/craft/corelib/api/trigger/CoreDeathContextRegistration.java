package emaki.jiuwu.craft.corelib.api.trigger;

import org.jetbrains.annotations.NotNull;

/**
 * Owner-scoped registration of a {@link CoreDeathContextProvider}; close is idempotent and should
 * run on disable
 *
 * <p>One owner holds at most one provider: registering again replaces the earlier one, so a reload
 * does not stack two contributors. Owner disable removes it automatically</p>
 */
public interface CoreDeathContextRegistration extends AutoCloseable {

    /** {@return whether the registration was accepted} */
    boolean successful();

    /** {@return a stable language key describing why the registration failed, or an empty string} */
    @NotNull
    String reasonKey();

    /** {@return whether this handle still holds a live registration} */
    boolean active();

    /** Revokes this registration. Idempotent */
    @Override
    void close();

    /**
     * Creates a failed handle, used when EmakiCoreLib is absent or the provider is {@code null}
     *
     * @param reasonKey stable language key
     * @return an inactive handle
     */
    static @NotNull CoreDeathContextRegistration unavailable(String reasonKey) {
        String resolved = reasonKey == null || reasonKey.isBlank() ? "corelib_unavailable" : reasonKey;
        return new CoreDeathContextRegistration() {

            @Override
            public boolean successful() {
                return false;
            }

            @Override
            public @NotNull String reasonKey() {
                return resolved;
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
