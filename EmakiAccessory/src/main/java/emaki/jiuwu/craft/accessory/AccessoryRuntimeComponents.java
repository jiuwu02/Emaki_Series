package emaki.jiuwu.craft.accessory;

import java.util.Map;

import emaki.jiuwu.craft.accessory.config.AppConfig;
import emaki.jiuwu.craft.accessory.editor.AccessoryEditorModule;
import emaki.jiuwu.craft.accessory.gui.AccessoryGuiService;
import emaki.jiuwu.craft.accessory.loader.AccessoryPageLoader;
import emaki.jiuwu.craft.accessory.loader.AccessoryPartLoader;
import emaki.jiuwu.craft.accessory.loader.AccessorySetLoader;
import emaki.jiuwu.craft.accessory.provider.AccessoryProviderRegistrar;
import emaki.jiuwu.craft.accessory.service.AccessoryAdminService;
import emaki.jiuwu.craft.accessory.service.AccessoryContributionService;
import emaki.jiuwu.craft.accessory.service.AccessorySetService;
import emaki.jiuwu.craft.accessory.service.AccessoryUniqueService;
import emaki.jiuwu.craft.accessory.service.AccessoryWriteSessionRegistry;
import emaki.jiuwu.craft.accessory.service.PlayerAccessoryStore;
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

record AccessoryRuntimeComponents(YamlConfigLoader<AppConfig> appConfigLoader,
        LanguageAccess languageLoader,
        MessageAccess messageService,
        BootstrapAccess bootstrapService,
        EmakiScheduling scheduling,
        ThreadOwnership threadOwnership,
        GuiService guiService,
        GuiTemplateLoader guiTemplateLoader,
        AccessoryPartLoader partLoader,
        AccessorySetLoader setLoader,
        AccessoryPageLoader pageLoader,
        AccessoryUniqueService uniqueService,
        PlayerAccessoryStore accessoryStore,
        AccessorySetService setService,
        AccessoryContributionService contributionService,
        AccessoryGuiService accessoryGuiService,
        AccessoryWriteSessionRegistry writeSessions,
        AccessoryAdminService adminService,
        AccessoryProviderRegistrar providerRegistrar,
        ChatInputService chatInputService,
        AccessoryEditorModule editorModule,
        EditorHost editorService) implements RuntimeComponents {

    @Override
    public Map<Class<?>, Object> services() {
        return RuntimeComponents.services(
                RuntimeComponents.component(MessageAccess.class, messageService),
                RuntimeComponents.component(LanguageAccess.class, languageLoader),
                RuntimeComponents.component(BootstrapAccess.class, bootstrapService),
                RuntimeComponents.component(EmakiScheduling.class, scheduling),
                RuntimeComponents.component(GuiService.class, guiService),
                RuntimeComponents.component(GuiTemplateLoader.class, guiTemplateLoader),
                RuntimeComponents.component(AccessoryPartLoader.class, partLoader),
                RuntimeComponents.component(AccessorySetLoader.class, setLoader),
                RuntimeComponents.component(AccessoryPageLoader.class, pageLoader),
                RuntimeComponents.component(PlayerAccessoryStore.class, accessoryStore),
                RuntimeComponents.component(AccessorySetService.class, setService),
                RuntimeComponents.component(AccessoryContributionService.class, contributionService),
                RuntimeComponents.component(AccessoryGuiService.class, accessoryGuiService),
                RuntimeComponents.component(AccessoryAdminService.class, adminService));
    }
}
