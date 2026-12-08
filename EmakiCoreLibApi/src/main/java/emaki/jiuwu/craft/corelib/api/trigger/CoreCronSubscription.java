package emaki.jiuwu.craft.corelib.api.trigger;

import org.jetbrains.annotations.NotNull;

/**
 * Owner-scoped cron schedule; close is idempotent and should run on disable
 *
 * <p>A cron schedule is a server-side moment with no Bukkit event behind it, so it cannot be mounted
 * lazily the way an event trigger is. EmakiCoreLib still creates the schedule only when a subscriber
 * asks for one, so a server that configures no cron expression pays nothing</p>
 */
public interface CoreCronSubscription extends AutoCloseable {

    /** {@return whether the schedule was accepted} */
    boolean successful();

    /** {@return the cron expression that was scheduled, or an empty string when it failed} */
    @NotNull
    String expression();

    /** {@return a stable language key describing why the schedule failed, or an empty string} */
    @NotNull
    String reasonKey();

    /** {@return whether this handle still holds a live schedule} */
    boolean active();

    /** Cancels this schedule. Idempotent */
    @Override
    void close();

    /**
     * Creates a failed handle, used when EmakiCoreLib is absent or the expression cannot be parsed
     *
     * @param reasonKey stable language key
     * @return an inactive handle
     */
    static @NotNull CoreCronSubscription unavailable(String reasonKey) {
        String resolved = reasonKey == null || reasonKey.isBlank() ? "corelib_unavailable" : reasonKey;
        return new CoreCronSubscription() {

            @Override
            public boolean successful() {
                return false;
            }

            @Override
            public @NotNull String expression() {
                return "";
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
