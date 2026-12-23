package emaki.jiuwu.craft.attribute;

import java.util.List;
import java.util.Map;

import org.bukkit.event.Listener;

import emaki.jiuwu.craft.attribute.api.EmakiAttributeApi;
import emaki.jiuwu.craft.attribute.bridge.MythicBridge;
import emaki.jiuwu.craft.attribute.command.AttributeCommand;
import emaki.jiuwu.craft.attribute.editor.AttributeEditorModule;
import emaki.jiuwu.craft.attribute.loader.AttributeBalanceRegistry;
import emaki.jiuwu.craft.attribute.loader.AttributePresetRegistry;
import emaki.jiuwu.craft.attribute.loader.AttributeRegistry;
import emaki.jiuwu.craft.attribute.loader.DamageTypeRegistry;
import emaki.jiuwu.craft.attribute.loader.DefaultProfileRegistry;
import emaki.jiuwu.craft.attribute.loader.LoreFormatRegistry;
import emaki.jiuwu.craft.attribute.loader.PdcReadRuleLoader;
import emaki.jiuwu.craft.attribute.service.AttributePointsGuiService;
import emaki.jiuwu.craft.attribute.service.AttributeService;
import emaki.jiuwu.craft.attribute.service.ContributionProviderRegistrationRegistry;
import emaki.jiuwu.craft.attribute.service.AttributeSlotRegistry;
import emaki.jiuwu.craft.attribute.service.ItemContributionGateRegistry;
import emaki.jiuwu.craft.attribute.script.AttributeScriptBridge;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.attribute.service.ParentAttributeDataStore;
import emaki.jiuwu.craft.attribute.service.ParentAttributeService;
import emaki.jiuwu.craft.attribute.service.PdcAttributeService;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.chat.ChatInputService;
import emaki.jiuwu.craft.corelib.api.editor.EditorHost;
import emaki.jiuwu.craft.corelib.api.gui.GuiService;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.runtime.RuntimeComponents;

record AttributeRuntimeComponents(EmakiScheduling scheduling,
        AttributeRegistry attributeRegistry,
        AttributeBalanceRegistry attributeBalanceRegistry,
        DamageTypeRegistry damageTypeRegistry,
        DefaultProfileRegistry defaultProfileRegistry,
        LoreFormatRegistry loreFormatRegistry,
        AttributePresetRegistry presetRegistry,
        PdcReadRuleLoader pdcReadRuleLoader,
        ItemContributionGateRegistry itemContributionGateRegistry,
        AttributeSlotRegistry attributeSlotRegistry,
        ContributionProviderRegistrationRegistry contributionProviderRegistrationRegistry,
        AttributeScriptBridge attributeScriptBridge,
        LanguageAccess languageLoader,
        MessageAccess messageService,
        EmakiAttributeApi.Bridge emakiAttributeBridge,
        PdcAttributeService pdcAttributeService,
        ParentAttributeDataStore parentAttributeDataStore,
        ParentAttributeService parentAttributeService,
        GuiTemplateLoader guiTemplateLoader,
        GuiService guiService,
        AttributePointsGuiService attributePointsGuiService,
        AttributeService attributeService,
        List<Listener> listeners,
        AttributeCommand command,
        MythicBridge mythicBridge,
        ChatInputService chatInputService,
        AttributeEditorModule editorModule,
        EditorHost editorService) implements RuntimeComponents {

    @Override
    public Map<Class<?>, Object> services() {
        return RuntimeComponents.services(
                RuntimeComponents.component(EmakiScheduling.class, scheduling),
                RuntimeComponents.component(AttributeRegistry.class, attributeRegistry),
                RuntimeComponents.component(AttributeBalanceRegistry.class, attributeBalanceRegistry),
                RuntimeComponents.component(DamageTypeRegistry.class, damageTypeRegistry),
                RuntimeComponents.component(DefaultProfileRegistry.class, defaultProfileRegistry),
                RuntimeComponents.component(LoreFormatRegistry.class, loreFormatRegistry),
                RuntimeComponents.component(AttributePresetRegistry.class, presetRegistry),
                RuntimeComponents.component(PdcReadRuleLoader.class, pdcReadRuleLoader),
                RuntimeComponents.component(ItemContributionGateRegistry.class, itemContributionGateRegistry),
                RuntimeComponents.component(AttributeSlotRegistry.class, attributeSlotRegistry),
                RuntimeComponents.component(ContributionProviderRegistrationRegistry.class, contributionProviderRegistrationRegistry),
                RuntimeComponents.component(AttributeScriptBridge.class, attributeScriptBridge),
                RuntimeComponents.component(LanguageAccess.class, languageLoader),
                RuntimeComponents.component(MessageAccess.class, messageService),
                RuntimeComponents.component(EmakiAttributeApi.Bridge.class, emakiAttributeBridge),
                RuntimeComponents.component(PdcAttributeService.class, pdcAttributeService),
                RuntimeComponents.component(ParentAttributeDataStore.class, parentAttributeDataStore),
                RuntimeComponents.component(ParentAttributeService.class, parentAttributeService),
                RuntimeComponents.component(GuiTemplateLoader.class, guiTemplateLoader),
                RuntimeComponents.component(GuiService.class, guiService),
                RuntimeComponents.component(AttributePointsGuiService.class, attributePointsGuiService),
                RuntimeComponents.component(AttributeService.class, attributeService),
                RuntimeComponents.component(AttributeCommand.class, command),
                RuntimeComponents.component(MythicBridge.class, mythicBridge)
        );
    }
}
