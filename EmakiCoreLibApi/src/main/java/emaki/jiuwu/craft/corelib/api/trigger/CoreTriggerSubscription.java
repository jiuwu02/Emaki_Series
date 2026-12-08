package emaki.jiuwu.craft.corelib.api.trigger;

import org.jetbrains.annotations.NotNull;

/**
 * Owner-scoped subscription to one built-in trigger; close is idempotent and should run on disable
 *
 * <p>A subscription is what mounts the Bukkit listener for its trigger. While no subscription is
 * live, EmakiCoreLib registers no listener for that trigger at all, so a server that never binds a
 * skill pays nothing per event</p>
 */
public interface CoreTriggerSubscription extends AutoCloseable {

    /** {@return whether the subscription was accepted} */
    boolean successful();

    /** {@return the bare trigger id subscribed to, or an empty string when the subscription failed} */
    @NotNull
    String triggerId();

    /** {@return a stable language key describing why the subscription failed, or an empty string} */
    @NotNull
    String reasonKey();

    /** {@return whether this handle still holds a live subscription} */
    boolean active();

    /** Revokes this subscription. Idempotent */
    @Override
    void close();

    /**
     * Creates a failed handle, used when EmakiCoreLib is absent or the trigger id is not built in
     *
     * @param reasonKey stable language key
     * @return an inactive handle
     */
    static @NotNull CoreTriggerSubscription unavailable(String reasonKey) {
        String resolved = reasonKey == null || reasonKey.isBlank() ? "corelib_unavailable" : reasonKey;
        return new CoreTriggerSubscription() {

            @Override
            public boolean successful() {
                return false;
            }

            @Override
            public @NotNull String triggerId() {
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
