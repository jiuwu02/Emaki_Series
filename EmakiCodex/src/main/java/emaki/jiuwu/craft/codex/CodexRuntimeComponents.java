package emaki.jiuwu.craft.codex;

import java.util.Map;

import emaki.jiuwu.craft.codex.advancement.AdvancementJsonBuilder;
import emaki.jiuwu.craft.codex.advancement.AdvancementPlatform;
import emaki.jiuwu.craft.codex.advancement.AdvancementRegistrar;
import emaki.jiuwu.craft.codex.advancement.AdvancementService;
import emaki.jiuwu.craft.codex.advancement.loader.AdvancementPageLoader;
import emaki.jiuwu.craft.codex.advancement.packet.AdvancementPacketGateway;
import emaki.jiuwu.craft.codex.advancement.trigger.AdvancementTriggerRegistry;
import emaki.jiuwu.craft.codex.advancement.trigger.CodexTriggerService;
import emaki.jiuwu.craft.codex.codex.gui.CodexGuiService;
import emaki.jiuwu.craft.codex.codex.loader.CodexCategoryLoader;
import emaki.jiuwu.craft.codex.codex.provider.CodexProviderRegistrar;
import emaki.jiuwu.craft.codex.codex.service.CodexEntryService;
import emaki.jiuwu.craft.codex.codex.service.PlayerCodexStore;
import emaki.jiuwu.craft.codex.config.AppConfig;
import emaki.jiuwu.craft.codex.editor.CodexEditorModule;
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

record CodexRuntimeComponents(YamlConfigLoader<AppConfig> appConfigLoader,
        LanguageAccess languageLoader,
        MessageAccess messageService,
        BootstrapAccess bootstrapService,
        AdvancementPageLoader advancementPageLoader,
        AdvancementPlatform advancementPlatform,
        AdvancementJsonBuilder advancementJsonBuilder,
        AdvancementRegistrar advancementRegistrar,
        AdvancementService advancementService,
        AdvancementPacketGateway advancementPacketGateway,
        AdvancementTriggerRegistry advancementTriggerRegistry,
        CodexTriggerService triggerService,
        EmakiScheduling scheduling,
        ThreadOwnership threadOwnership,
        GuiService guiService,
        GuiTemplateLoader guiTemplateLoader,
        CodexCategoryLoader codexCategoryLoader,
        PlayerCodexStore codexStore,
        CodexProviderRegistrar codexProviderRegistrar,
        CodexEntryService codexEntryService,
        CodexGuiService codexGuiService,
        ChatInputService chatInputService,
        CodexEditorModule editorModule,
        EditorHost editorService) implements RuntimeComponents {

    @Override
    public Map<Class<?>, Object> services() {
        return RuntimeComponents.services(
                RuntimeComponents.component(YamlConfigLoader.class, appConfigLoader),
                RuntimeComponents.component(LanguageAccess.class, languageLoader),
                RuntimeComponents.component(MessageAccess.class, messageService),
                RuntimeComponents.component(BootstrapAccess.class, bootstrapService),
                RuntimeComponents.component(AdvancementPageLoader.class, advancementPageLoader),
                RuntimeComponents.component(AdvancementPlatform.class, advancementPlatform),
                RuntimeComponents.component(AdvancementJsonBuilder.class, advancementJsonBuilder),
                RuntimeComponents.component(AdvancementRegistrar.class, advancementRegistrar),
                RuntimeComponents.component(AdvancementService.class, advancementService),
                RuntimeComponents.component(AdvancementPacketGateway.class, advancementPacketGateway),
                RuntimeComponents.component(AdvancementTriggerRegistry.class, advancementTriggerRegistry),
                RuntimeComponents.component(CodexTriggerService.class, triggerService),
                RuntimeComponents.component(EmakiScheduling.class, scheduling),
                RuntimeComponents.component(ThreadOwnership.class, threadOwnership),
                RuntimeComponents.component(GuiService.class, guiService),
                RuntimeComponents.component(GuiTemplateLoader.class, guiTemplateLoader),
                RuntimeComponents.component(CodexCategoryLoader.class, codexCategoryLoader),
                RuntimeComponents.component(PlayerCodexStore.class, codexStore),
                RuntimeComponents.component(CodexProviderRegistrar.class, codexProviderRegistrar),
                RuntimeComponents.component(CodexEntryService.class, codexEntryService),
                RuntimeComponents.component(CodexGuiService.class, codexGuiService)
        );
    }
}
