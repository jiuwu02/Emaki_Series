package emaki.jiuwu.craft.item.config;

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
import emaki.jiuwu.craft.item.EmakiItemPlugin;

public final class ItemConfigPrecheckContributor extends AbstractModuleConfigPrecheckContributor {

    private final EmakiItemPlugin plugin;

    public ItemConfigPrecheckContributor(EmakiItemPlugin plugin) {
        super("item", plugin::messageService);
        this.plugin = plugin;
    }

    @Override
    public ConfigPrecheckResult check(CoreLibConfig config, ConfigPrecheckContext context) {
        List<ConfigPrecheckIssue> issues = new ArrayList<>();
        checkFile(new File(plugin.getDataFolder(), "config.yml"), "config.yml", issues);
        checkDirectory(new File(plugin.getDataFolder(), "items"), "items", issues);
        checkDirectory(new File(plugin.getDataFolder(), "sets"), "sets", issues);
        checkDirectory(new File(plugin.getDataFolder(), "gui"), "gui", issues);
        issues.addAll(ItemRequirementSchemaValidator.validateDirectory(module(),
                new File(plugin.getDataFolder(), "items"), "items"));
        issues.addAll(ItemRequirementSchemaValidator.validateDirectory(module(),
                new File(plugin.getDataFolder(), "sets"), "sets"));
        if (issues.isEmpty()) {
            addMessageIssue("config.yml", INFO, "passed", issues);
        }
        return new ConfigPrecheckResult(module(), issues);
    }
}
