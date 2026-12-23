package emaki.jiuwu.craft.gem.config;

import static emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckSeverity.INFO;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import emaki.jiuwu.craft.corelib.api.CoreLibConfig;
import emaki.jiuwu.craft.corelib.api.config.precheck.AbstractModuleConfigPrecheckContributor;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckContext;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckIssue;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckResult;
import emaki.jiuwu.craft.corelib.api.config.precheck.ItemRequirementSchemaValidator;
import emaki.jiuwu.craft.gem.EmakiGemPlugin;

public final class GemConfigPrecheckContributor extends AbstractModuleConfigPrecheckContributor {

    private final EmakiGemPlugin plugin;

    public GemConfigPrecheckContributor(EmakiGemPlugin plugin) {
        super("gem", plugin::messageService);
        this.plugin = plugin;
    }

    @Override
    public ConfigPrecheckResult check(CoreLibConfig config, ConfigPrecheckContext context) {
        List<ConfigPrecheckIssue> issues = new ArrayList<>();
        checkFile(new File(plugin.getDataFolder(), "config.yml"), "config.yml", issues);
        checkDirectory(new File(plugin.getDataFolder(), "gems"), "gems", issues);
        checkDirectory(new File(plugin.getDataFolder(), "items"), "items", issues);
        checkDirectory(new File(plugin.getDataFolder(), "resonances"), "resonances", issues);
        checkDirectory(new File(plugin.getDataFolder(), "conditions"), "conditions", issues);
        checkDirectory(new File(plugin.getDataFolder(), "gui"), "gui", issues);
        addLoaderIssues("gems", plugin.gemLoader() == null ? null : plugin.gemLoader().issues(), issues);
        addLoaderIssues("items", plugin.gemItemLoader() == null ? null : plugin.gemItemLoader().issues(), issues);
        addLoaderIssues("resonances", plugin.resonanceLoader() == null ? null : plugin.resonanceLoader().issues(), issues);
        issues.addAll(ItemRequirementSchemaValidator.validateDirectory(module(),
                new File(plugin.getDataFolder(), "gems"), "gems"));
        issues.addAll(ItemRequirementSchemaValidator.validateDirectory(module(),
                new File(plugin.getDataFolder(), "items"), "items"));
        issues.addAll(ItemRequirementSchemaValidator.validateDirectory(module(),
                new File(plugin.getDataFolder(), "resonances"), "resonances"));
        if (issues.isEmpty()) {
            addMessageIssue("config.yml", INFO, "passed", issues);
        }
        return new ConfigPrecheckResult(module(), issues);
    }
}
