package emaki.jiuwu.craft.corelib.api.config.precheck;

import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckFixAction;

import emaki.jiuwu.craft.corelib.api.text.Texts;

public record ConfigPrecheckFixOutcome(String module, String path, ConfigPrecheckFixAction.Kind kind, boolean applied) {

    public ConfigPrecheckFixOutcome {
        module = Texts.isBlank(module) ? "corelib" : Texts.lower(module);
        path = Texts.toStringSafe(path);
        kind = kind == null ? ConfigPrecheckFixAction.Kind.COPY_RESOURCE : kind;
    }
}