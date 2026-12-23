package emaki.jiuwu.craft.corelib.api.debug;

/** Public provider contract for module debug logging. */
public interface DebugLoggerProvider {
    DebugLoggerAccess debugLogger();

    default boolean globalDebugEnabled() {
        return DebugLoggerAccess.isGlobalAllEnabled();
    }

    default void setGlobalDebugEnabled(boolean enabled) {
        DebugLoggerAccess.setGlobalAllEnabled(enabled);
    }
}
