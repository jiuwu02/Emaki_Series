package emaki.jiuwu.craft.corelib.api.config.precheck;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckService;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckContributor;

import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckReport;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckMessages;

import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;

public final class ConfigPrecheckLifecycleSupport {

    private ConfigPrecheckLifecycleSupport() {
    }

    public static void register(ConfigPrecheckContributor contributor) {
        if (contributor == null || Texts.isBlank(contributor.module())) {
            return;
        }
        EmakiCoreLibApi.requireService(ConfigPrecheckService.class).registry().register(contributor);
    }

    public static void unregister(String moduleId) {
        if (Texts.isBlank(moduleId)) {
            return;
        }
        EmakiCoreLibApi.requireService(ConfigPrecheckService.class).registry().unregister(moduleId);
    }

    public static void logReport(MessageAccess messages, String moduleId) {
        if (messages == null || Texts.isBlank(moduleId)) {
            return;
        }
        ConfigPrecheckReport report = EmakiCoreLibApi.requireService(ConfigPrecheckService.class).checkModule(EmakiCoreLibApi.configModel(), moduleId);
        ConfigPrecheckMessages.logReport(messages, moduleId, report);
    }

}
