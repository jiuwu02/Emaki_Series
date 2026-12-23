package emaki.jiuwu.craft.forge.config;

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
import emaki.jiuwu.craft.forge.EmakiForgePlugin;

public final class ForgeConfigPrecheckContributor extends AbstractModuleConfigPrecheckContributor {

    private final EmakiForgePlugin plugin;

    public ForgeConfigPrecheckContributor(EmakiForgePlugin plugin) {
        super("forge", plugin::messageService);
        this.plugin = plugin;
    }

    @Override
    public ConfigPrecheckResult check(CoreLibConfig config, ConfigPrecheckContext context) {
        List<ConfigPrecheckIssue> issues = new ArrayList<>();
        checkFile(new File(plugin.getDataFolder(), "config.yml"), "config.yml", issues);
        checkDirectory(new File(plugin.getDataFolder(), "recipes"), "recipes", issues);
        checkDirectory(new File(plugin.getDataFolder(), "gui"), "gui", issues);
        addLoaderIssues("recipes", plugin.recipeLoader() == null ? null : plugin.recipeLoader().issues(), issues);
        issues.addAll(ItemRequirementSchemaValidator.validateDirectory(module(),
                new File(plugin.getDataFolder(), "recipes"), "recipes"));
        if (issues.isEmpty()) {
            addMessageIssue("config.yml", INFO, "passed", issues);
        }
        return new ConfigPrecheckResult(module(), issues);
    }
}
