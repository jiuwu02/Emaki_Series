package emaki.jiuwu.craft.team.api;

import org.jetbrains.annotations.Nullable;

/**
 * Static access point for the EmakiTeam runtime.
 *
 * <p>EmakiTeam installs one {@link Bridge} on enable and removes it on
 * disable. Consumers check {@link #available()} first and treat {@code false}
 * as "team features are not served", never as an exception path. The bridge is
 * the single contract surface: queries, full writes and teleport requests.
 */
public final class EmakiTeamApi {

    /**
     * The combined contract served by the EmakiTeam runtime.
     */
    public interface Bridge extends TeamQueryApi, TeamApi, TeamTeleportApi {

        /**
         * {@return the runtime plugin version serving this bridge}
         */
        String runtimeVersion();
    }

    private static volatile Bridge bridge;

    private EmakiTeamApi() {
    }

    /**
     * Installs the runtime bridge.
     *
     * @param bridge the bridge instance, must not be {@code null}
     */
    public static void install(Bridge bridge) {
        EmakiTeamApi.bridge = bridge;
    }

    /**
     * Removes the runtime bridge when it is the one currently installed.
     *
     * @param bridge the bridge instance to remove
     */
    public static void uninstall(@Nullable Bridge bridge) {
        if (EmakiTeamApi.bridge == bridge) {
            EmakiTeamApi.bridge = null;
        }
    }

    /**
     * {@return whether a runtime bridge is currently installed}
     */
    public static boolean available() {
        return bridge != null;
    }

    /**
     * {@return the installed bridge}, or {@code null} when EmakiTeam is absent
     */
    public static @Nullable Bridge bridge() {
        return bridge;
    }
}
