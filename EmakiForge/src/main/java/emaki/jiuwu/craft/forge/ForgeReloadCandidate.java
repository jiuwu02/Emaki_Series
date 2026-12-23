package emaki.jiuwu.craft.forge;

import java.util.Objects;

import emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.bootstrap.BootstrapAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.forge.config.AppConfig;
import emaki.jiuwu.craft.forge.loader.RecipeLoader;
import emaki.jiuwu.craft.forge.service.ForgeLookupIndex;

record ForgeReloadCandidate(long generation,
                            YamlConfigLoader<AppConfig> appConfigLoader,
                            LanguageAccess languageLoader,
                            MessageAccess messageService,
                            BootstrapAccess bootstrapService,
                            RecipeLoader recipeLoader,
                            GuiTemplateLoader guiTemplateLoader,
                            RecipeLoader.RecipeLoadReport recipeReport,
                            ForgeLookupIndex.Snapshot lookupSnapshot,
                            long loadDurationNanos) {

    ForgeReloadCandidate {
        appConfigLoader = Objects.requireNonNull(appConfigLoader, "appConfigLoader");
        languageLoader = Objects.requireNonNull(languageLoader, "languageLoader");
        messageService = Objects.requireNonNull(messageService, "messageService");
        bootstrapService = Objects.requireNonNull(bootstrapService, "bootstrapService");
        recipeLoader = Objects.requireNonNull(recipeLoader, "recipeLoader");
        guiTemplateLoader = Objects.requireNonNull(guiTemplateLoader, "guiTemplateLoader");
        recipeReport = recipeReport == null ? RecipeLoader.RecipeLoadReport.empty(generation) : recipeReport;
        lookupSnapshot = lookupSnapshot == null ? ForgeLookupIndex.Snapshot.empty(generation) : lookupSnapshot;
        loadDurationNanos = Math.max(0L, loadDurationNanos);
    }

    boolean blocking() {
        return recipeReport.hasBlockingIssues();
    }
}
