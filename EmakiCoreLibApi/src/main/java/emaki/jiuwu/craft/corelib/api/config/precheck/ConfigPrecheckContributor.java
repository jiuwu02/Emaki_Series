package emaki.jiuwu.craft.corelib.api.config.precheck;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckContext;

import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckResult;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckFixAction;

import emaki.jiuwu.craft.corelib.api.CoreLibConfig;

public interface ConfigPrecheckContributor {

    String module();

    ConfigPrecheckResult check(CoreLibConfig config, ConfigPrecheckContext context);

    default boolean supportsFix() {
        return false;
    }

    default boolean applyFix(ConfigPrecheckFixAction fix) {
        return false;
    }
}
