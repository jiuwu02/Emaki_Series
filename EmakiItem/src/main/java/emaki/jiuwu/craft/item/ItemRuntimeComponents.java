package emaki.jiuwu.craft.item;

import java.util.Map;

import emaki.jiuwu.craft.corelib.api.bootstrap.BootstrapAccess;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.chat.ChatInputService;
import emaki.jiuwu.craft.corelib.api.editor.EditorHost;
import emaki.jiuwu.craft.corelib.api.gui.GuiService;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader;
import emaki.jiuwu.craft.item.integration.ItemAttributeBridge;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceAccess;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.pdc.PdcService;
import emaki.jiuwu.craft.corelib.api.runtime.RuntimeComponents;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.item.config.AppConfig;
import emaki.jiuwu.craft.item.editor.ItemEditorModule;
import emaki.jiuwu.craft.item.loader.EmakiItemLoader;
import emaki.jiuwu.craft.item.loader.EmakiItemSetLoader;
import emaki.jiuwu.craft.item.loader.ItemPackLoader;
import emaki.jiuwu.craft.item.service.EmakiItemActionService;
import emaki.jiuwu.craft.item.service.EmakiItemConditionChecker;
import emaki.jiuwu.craft.item.service.EmakiItemEffectRegistry;
import emaki.jiuwu.craft.item.service.EmakiItemFactory;
import emaki.jiuwu.craft.item.service.EmakiItemIdentifier;
import emaki.jiuwu.craft.item.service.EmakiItemIdResolver;
import emaki.jiuwu.craft.item.service.EmakiItemLayerPreviewRegistry;
import emaki.jiuwu.craft.item.service.EmakiItemLayerPreviewService;
import emaki.jiuwu.craft.item.service.EmakiItemPdcWriter;
import emaki.jiuwu.craft.item.service.EmakiItemSetService;
import emaki.jiuwu.craft.item.service.EmakiItemStateService;
import emaki.jiuwu.craft.item.service.EmakiItemUpdateService;
import emaki.jiuwu.craft.item.service.ItemComponentInspector;
import emaki.jiuwu.craft.item.service.ItemComponentPlaceholderResolver;
import emaki.jiuwu.craft.item.service.ItemBrowserGuiService;
import emaki.jiuwu.craft.item.service.ItemRepairGuiService;
import emaki.jiuwu.craft.item.service.ItemRepairService;
import emaki.jiuwu.craft.item.service.ItemStatePreservationService;
import emaki.jiuwu.craft.item.trigger.ProficiencyGuard;

record ItemRuntimeComponents(EmakiScheduling scheduling,
        YamlConfigLoader<AppConfig> appConfigLoader,
        LanguageAccess languageLoader,
        MessageAccess messageService,
        BootstrapAccess bootstrapService,
        GuiTemplateLoader guiTemplateLoader,
        GuiService guiService,
        EmakiItemLoader itemLoader,
        EmakiItemSetLoader setLoader,
        ItemPackLoader packLoader,
        EmakiItemIdResolver idResolver,
        EmakiItemLayerPreviewRegistry layerPreviewRegistry,
        EmakiItemLayerPreviewService layerPreviewService,
        EmakiItemEffectRegistry effectRegistry,
        EmakiItemIdentifier identifier,
        EmakiItemPdcWriter pdcWriter,
        EmakiItemFactory itemFactory,
        EmakiItemUpdateService updateService,
        EmakiItemSetService setService,
        EmakiItemStateService stateService,
        ItemStatePreservationService statePreservation,
        ProficiencyGuard proficiencyGuard,
        EmakiItemActionService actionService,
        EmakiItemConditionChecker conditionChecker,
        ItemComponentInspector componentInspector,
        ItemComponentPlaceholderResolver componentPlaceholderResolver,
        ItemSourceAccess itemSourceService,
        ItemAttributeBridge pdcAttributeGateway,
        PdcService pdcService,
        ItemRepairService repairService,
        ItemRepairGuiService repairGuiService,
        ItemBrowserGuiService browserGuiService,
        ChatInputService chatInputService,
        ItemEditorModule editorModule,
        EditorHost editorService) implements RuntimeComponents {

    @Override
    public Map<Class<?>, Object> services() {
        return RuntimeComponents.services(
                RuntimeComponents.component(EmakiScheduling.class, scheduling),
                RuntimeComponents.component(YamlConfigLoader.class, appConfigLoader),
                RuntimeComponents.component(LanguageAccess.class, languageLoader),
                RuntimeComponents.component(MessageAccess.class, messageService),
                RuntimeComponents.component(BootstrapAccess.class, bootstrapService),
                RuntimeComponents.component(GuiTemplateLoader.class, guiTemplateLoader),
                RuntimeComponents.component(GuiService.class, guiService),
                RuntimeComponents.component(EmakiItemLoader.class, itemLoader),
                RuntimeComponents.component(EmakiItemSetLoader.class, setLoader),
                RuntimeComponents.component(ItemPackLoader.class, packLoader),
                RuntimeComponents.component(EmakiItemIdResolver.class, idResolver),
                RuntimeComponents.component(EmakiItemLayerPreviewRegistry.class, layerPreviewRegistry),
                RuntimeComponents.component(EmakiItemLayerPreviewService.class, layerPreviewService),
                RuntimeComponents.component(EmakiItemEffectRegistry.class, effectRegistry),
                RuntimeComponents.component(EmakiItemIdentifier.class, identifier),
                RuntimeComponents.component(EmakiItemPdcWriter.class, pdcWriter),
                RuntimeComponents.component(EmakiItemFactory.class, itemFactory),
                RuntimeComponents.component(EmakiItemUpdateService.class, updateService),
                RuntimeComponents.component(EmakiItemSetService.class, setService),
                RuntimeComponents.component(EmakiItemStateService.class, stateService),
                RuntimeComponents.component(ItemStatePreservationService.class, statePreservation),
                RuntimeComponents.component(ProficiencyGuard.class, proficiencyGuard),
                RuntimeComponents.component(EmakiItemActionService.class, actionService),
                RuntimeComponents.component(EmakiItemConditionChecker.class, conditionChecker),
                RuntimeComponents.component(ItemComponentInspector.class, componentInspector),
                RuntimeComponents.component(ItemComponentPlaceholderResolver.class, componentPlaceholderResolver),
                RuntimeComponents.component(ItemSourceAccess.class, itemSourceService),
                RuntimeComponents.component(ItemAttributeBridge.class, pdcAttributeGateway),
                RuntimeComponents.component(PdcService.class, pdcService),
                RuntimeComponents.component(ItemRepairService.class, repairService),
                RuntimeComponents.component(ItemRepairGuiService.class, repairGuiService),
                RuntimeComponents.component(ItemBrowserGuiService.class, browserGuiService)
        );
    }
}
