package emaki.jiuwu.craft.forge;

import java.util.Map;

import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.execution.ThreadOwnership;
import emaki.jiuwu.craft.corelib.api.chat.ChatInputService;
import emaki.jiuwu.craft.corelib.api.editor.EditorHost;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader;
import emaki.jiuwu.craft.corelib.api.gui.GuiService;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.runtime.RuntimeComponents;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.forge.loader.PlayerDataStore;
import emaki.jiuwu.craft.forge.loader.RecipeLoader;
import emaki.jiuwu.craft.corelib.api.bootstrap.BootstrapAccess;
import emaki.jiuwu.craft.forge.service.ForgeGuiService;
import emaki.jiuwu.craft.forge.service.ForgeItemRefreshService;
import emaki.jiuwu.craft.forge.service.ForgeService;
import emaki.jiuwu.craft.forge.service.ItemIdentifierService;
import emaki.jiuwu.craft.forge.service.RecipeBookGuiService;
import emaki.jiuwu.craft.forge.config.AppConfig;
import emaki.jiuwu.craft.forge.editor.ForgeEditorModule;
import emaki.jiuwu.craft.forge.integration.ForgeAttributeBridge;

record ForgeRuntimeComponents(YamlConfigLoader<AppConfig> appConfigLoader,
        EmakiScheduling scheduling,
        ThreadOwnership threadOwnership,
        LanguageAccess languageLoader,
        RecipeLoader recipeLoader,
        GuiTemplateLoader guiTemplateLoader,
        PlayerDataStore playerDataStore,
        MessageAccess messageService,
        BootstrapAccess bootstrapService,
        GuiService guiService,
        ItemIdentifierService itemIdentifierService,
        ForgeAttributeBridge pdcAttributeGateway,
        ForgeItemRefreshService itemRefreshService,
        ForgeService forgeService,
        ForgeGuiService forgeGuiService,
        RecipeBookGuiService recipeBookGuiService,
        ChatInputService chatInputService,
        ForgeEditorModule editorModule,
        EditorHost editorService) implements RuntimeComponents {

    @Override
    public Map<Class<?>, Object> services() {
        return RuntimeComponents.services(
                RuntimeComponents.component(YamlConfigLoader.class, appConfigLoader),
                RuntimeComponents.component(EmakiScheduling.class, scheduling),
                RuntimeComponents.component(ThreadOwnership.class, threadOwnership),
                RuntimeComponents.component(LanguageAccess.class, languageLoader),
                RuntimeComponents.component(RecipeLoader.class, recipeLoader),
                RuntimeComponents.component(GuiTemplateLoader.class, guiTemplateLoader),
                RuntimeComponents.component(PlayerDataStore.class, playerDataStore),
                RuntimeComponents.component(MessageAccess.class, messageService),
                RuntimeComponents.component(BootstrapAccess.class, bootstrapService),
                RuntimeComponents.component(GuiService.class, guiService),
                RuntimeComponents.component(ItemIdentifierService.class, itemIdentifierService),
                RuntimeComponents.component(ForgeAttributeBridge.class, pdcAttributeGateway),
                RuntimeComponents.component(ForgeItemRefreshService.class, itemRefreshService),
                RuntimeComponents.component(ForgeService.class, forgeService),
                RuntimeComponents.component(ForgeGuiService.class, forgeGuiService),
                RuntimeComponents.component(RecipeBookGuiService.class, recipeBookGuiService)
        );
    }
}
