package emaki.jiuwu.craft.strengthen;

import java.util.Map;

import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.execution.ThreadOwnership;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader;
import emaki.jiuwu.craft.corelib.api.gui.GuiService;
import emaki.jiuwu.craft.strengthen.integration.StrengthenAttributeBridge;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceAccess;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.runtime.RuntimeComponents;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.corelib.api.bootstrap.BootstrapAccess;
import emaki.jiuwu.craft.corelib.api.chat.ChatInputService;
import emaki.jiuwu.craft.corelib.api.editor.EditorHost;
import emaki.jiuwu.craft.strengthen.config.AppConfig;
import emaki.jiuwu.craft.strengthen.editor.StrengthenEditorModule;
import emaki.jiuwu.craft.strengthen.enhancement.EnhancementAttemptService;
import emaki.jiuwu.craft.strengthen.enhancement.affix.AffixGuiService;
import emaki.jiuwu.craft.strengthen.enhancement.affix.AffixSelectionService;
import emaki.jiuwu.craft.strengthen.enhancement.mastery.MasteryProgressService;
import emaki.jiuwu.craft.strengthen.enhancement.pity.InMemoryPityStateStore;
import emaki.jiuwu.craft.strengthen.enhancement.recipe.EnhancementRecipeLoader;
import emaki.jiuwu.craft.strengthen.enhancement.target.EnhancementTargetRegistry;
import emaki.jiuwu.craft.strengthen.loader.StrengthenRecipeLoader;
import emaki.jiuwu.craft.strengthen.service.ChanceCalculator;
import emaki.jiuwu.craft.strengthen.service.StrengthenRecipeResolver;
import emaki.jiuwu.craft.strengthen.service.StrengthenActionCoordinator;
import emaki.jiuwu.craft.strengthen.service.StrengthenAttemptService;
import emaki.jiuwu.craft.strengthen.service.StrengthenEconomyService;
import emaki.jiuwu.craft.strengthen.service.StrengthenGuiService;
import emaki.jiuwu.craft.strengthen.service.StrengthenRefreshService;
import emaki.jiuwu.craft.strengthen.service.StrengthenSnapshotBuilder;
import emaki.jiuwu.craft.strengthen.service.StrengthenTransferService;

record StrengthenRuntimeComponents(EmakiScheduling scheduling,
        ThreadOwnership threadOwnership,
        YamlConfigLoader<AppConfig> appConfigLoader,
        LanguageAccess languageLoader,
        StrengthenRecipeLoader recipeLoader,
        GuiTemplateLoader guiTemplateLoader,
        MessageAccess messageService,
        BootstrapAccess bootstrapService,
        GuiService guiService,
        ItemSourceAccess coreItemSourceAccess,
        StrengthenAttributeBridge pdcAttributeGateway,
        StrengthenAttributeBridge affixAttributeGateway,
        StrengthenRecipeResolver recipeResolver,
        ChanceCalculator chanceCalculator,
        StrengthenEconomyService economyService,
        StrengthenSnapshotBuilder snapshotBuilder,
        StrengthenActionCoordinator actionCoordinator,
        StrengthenAttemptService attemptService,
        StrengthenTransferService transferService,
        StrengthenRefreshService refreshService,
        StrengthenGuiService strengthenGuiService,
        EnhancementRecipeLoader enhancementRecipeLoader,
        EnhancementTargetRegistry enhancementTargetRegistry,
        InMemoryPityStateStore pityStateStore,
        EnhancementAttemptService enhancementAttemptService,
        AffixSelectionService affixSelectionService,
        AffixGuiService affixGuiService,
        MasteryProgressService masteryProgressService,
        ChatInputService chatInputService,
        StrengthenEditorModule editorModule,
        EditorHost editorService) implements RuntimeComponents {

    @Override
    public Map<Class<?>, Object> services() {
        return RuntimeComponents.services(
                RuntimeComponents.component(EmakiScheduling.class, scheduling),
                RuntimeComponents.component(ThreadOwnership.class, threadOwnership),
                RuntimeComponents.component(YamlConfigLoader.class, appConfigLoader),
                RuntimeComponents.component(LanguageAccess.class, languageLoader),
                RuntimeComponents.component(StrengthenRecipeLoader.class, recipeLoader),
                RuntimeComponents.component(GuiTemplateLoader.class, guiTemplateLoader),
                RuntimeComponents.component(MessageAccess.class, messageService),
                RuntimeComponents.component(BootstrapAccess.class, bootstrapService),
                RuntimeComponents.component(GuiService.class, guiService),
                RuntimeComponents.component(ItemSourceAccess.class, coreItemSourceAccess),
                RuntimeComponents.component(StrengthenAttributeBridge.class, pdcAttributeGateway),
                RuntimeComponents.component(StrengthenRecipeResolver.class, recipeResolver),
                RuntimeComponents.component(ChanceCalculator.class, chanceCalculator),
                RuntimeComponents.component(StrengthenEconomyService.class, economyService),
                RuntimeComponents.component(StrengthenSnapshotBuilder.class, snapshotBuilder),
                RuntimeComponents.component(StrengthenActionCoordinator.class, actionCoordinator),
                RuntimeComponents.component(StrengthenAttemptService.class, attemptService),
                RuntimeComponents.component(StrengthenTransferService.class, transferService),
                RuntimeComponents.component(StrengthenRefreshService.class, refreshService),
                RuntimeComponents.component(StrengthenGuiService.class, strengthenGuiService),
                RuntimeComponents.component(EnhancementRecipeLoader.class, enhancementRecipeLoader),
                RuntimeComponents.component(EnhancementTargetRegistry.class, enhancementTargetRegistry),
                RuntimeComponents.component(InMemoryPityStateStore.class, pityStateStore),
                RuntimeComponents.component(EnhancementAttemptService.class, enhancementAttemptService),
                RuntimeComponents.component(AffixSelectionService.class, affixSelectionService),
                RuntimeComponents.component(AffixGuiService.class, affixGuiService),
                RuntimeComponents.component(MasteryProgressService.class, masteryProgressService)
        );
    }
}
