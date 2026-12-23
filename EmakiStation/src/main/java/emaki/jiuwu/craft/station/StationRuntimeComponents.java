package emaki.jiuwu.craft.station;

import java.util.Map;

import emaki.jiuwu.craft.corelib.api.bootstrap.BootstrapAccess;
import emaki.jiuwu.craft.corelib.api.chat.ChatInputService;
import emaki.jiuwu.craft.corelib.api.editor.EditorHost;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.execution.ThreadOwnership;
import emaki.jiuwu.craft.corelib.api.gui.GuiService;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.runtime.RuntimeComponents;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.station.config.AppConfig;
import emaki.jiuwu.craft.station.definition.StationLoader;
import emaki.jiuwu.craft.station.dismantle.DismantleRecipeLoader;
import emaki.jiuwu.craft.station.dismantle.DismantleService;
import emaki.jiuwu.craft.station.dismantle.DismantleStationLoader;
import emaki.jiuwu.craft.station.editor.StationEditorModule;
import emaki.jiuwu.craft.station.gui.StationGuiService;
import emaki.jiuwu.craft.station.material.BackpackChannel;
import emaki.jiuwu.craft.station.material.MergedMaterialChannel;
import emaki.jiuwu.craft.station.material.OutputDelivery;
import emaki.jiuwu.craft.station.material.StationCapabilities;
import emaki.jiuwu.craft.station.material.StorageChannel;
import emaki.jiuwu.craft.station.queue.QueueService;
import emaki.jiuwu.craft.station.queue.QueueStore;
import emaki.jiuwu.craft.station.queue.QueueTicker;
import emaki.jiuwu.craft.station.queue.QueueUnlockService;
import emaki.jiuwu.craft.station.queue.QueueUnlockStore;
import emaki.jiuwu.craft.station.queue.StationCraftService;
import emaki.jiuwu.craft.station.queue.StationQueueUnlockService;
import emaki.jiuwu.craft.station.recipe.RecipeLoader;

record StationRuntimeComponents(YamlConfigLoader<AppConfig> appConfigLoader,
        LanguageAccess languageLoader,
        MessageAccess messageService,
        BootstrapAccess bootstrapService,
        EmakiScheduling scheduling,
        ThreadOwnership threadOwnership,
        GuiService guiService,
        GuiTemplateLoader layoutLoader,
        StationLoader stationLoader,
        RecipeLoader recipeLoader,
        DismantleStationLoader dismantleStationLoader,
        DismantleRecipeLoader dismantleRecipeLoader,
        DismantleService dismantleService,
        StationCapabilities capabilities,
        BackpackChannel backpackChannel,
        StorageChannel storageChannel,
        MergedMaterialChannel materialChannel,
        OutputDelivery outputDelivery,
        QueueStore queueStore,
        QueueService queueService,
        QueueUnlockStore unlockStore,
        QueueUnlockService unlockService,
        StationQueueUnlockService purchaseService,
        StationCraftService craftService,
        StationGuiService stationGuiService,
        QueueTicker queueTicker,
        ChatInputService chatInputService,
        StationEditorModule editorModule,
        EditorHost editorService) implements RuntimeComponents {

    @Override
    public Map<Class<?>, Object> services() {
        return RuntimeComponents.services(
                RuntimeComponents.component(MessageAccess.class, messageService),
                RuntimeComponents.component(LanguageAccess.class, languageLoader),
                RuntimeComponents.component(BootstrapAccess.class, bootstrapService),
                RuntimeComponents.component(EmakiScheduling.class, scheduling),
                RuntimeComponents.component(GuiService.class, guiService),
                RuntimeComponents.component(GuiTemplateLoader.class, layoutLoader),
                RuntimeComponents.component(StationLoader.class, stationLoader),
                RuntimeComponents.component(RecipeLoader.class, recipeLoader),
                RuntimeComponents.component(DismantleService.class, dismantleService),
                RuntimeComponents.component(QueueService.class, queueService),
                RuntimeComponents.component(QueueUnlockService.class, unlockService),
                RuntimeComponents.component(StationCraftService.class, craftService),
                RuntimeComponents.component(StationGuiService.class, stationGuiService));
    }
}
