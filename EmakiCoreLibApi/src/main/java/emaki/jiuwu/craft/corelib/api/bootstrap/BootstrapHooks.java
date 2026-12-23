package emaki.jiuwu.craft.corelib.api.bootstrap;

import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;

/** Public hooks for the module resource bootstrap sequence. */
public interface BootstrapHooks {

    default void beforeBootstrap() {
    }

    default void afterBootstrap() {
    }

    default boolean shouldInstallDefaultData() {
        return true;
    }

    default void afterVersionedMerge(String relativePath, YamlSection runtime, YamlSection bundled) {
    }
}
