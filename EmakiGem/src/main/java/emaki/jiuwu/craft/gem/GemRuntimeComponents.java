package emaki.jiuwu.craft.gem;

import java.util.Map;

import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.bootstrap.BootstrapAccess;
import emaki.jiuwu.craft.corelib.api.chat.ChatInputService;
import emaki.jiuwu.craft.corelib.api.editor.EditorHost;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader;
import emaki.jiuwu.craft.corelib.api.gui.GuiService;
import emaki.jiuwu.craft.gem.integration.GemAttributeBridge;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceAccess;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.runtime.RuntimeComponents;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.gem.config.AppConfig;
import emaki.jiuwu.craft.gem.editor.GemEditorModule;
import emaki.jiuwu.craft.gem.loader.GemItemLoader;
import emaki.jiuwu.craft.gem.loader.GemLoader;
import emaki.jiuwu.craft.gem.service.GemActionCoordinator;
import emaki.jiuwu.craft.gem.service.GemEconomyService;
import emaki.jiuwu.craft.gem.service.GemExtractService;
import emaki.jiuwu.craft.gem.service.GemGuiService;
import emaki.jiuwu.craft.gem.service.GemInlayService;
import emaki.jiuwu.craft.gem.service.GemItemFactory;
import emaki.jiuwu.craft.gem.service.GemItemMatcher;
import emaki.jiuwu.craft.gem.service.GemPdcAttributeWriter;
import emaki.jiuwu.craft.gem.service.GemRerollSessionService;
import emaki.jiuwu.craft.gem.service.GemSnapshotBuilder;
import emaki.jiuwu.craft.gem.service.GemStateService;
import emaki.jiuwu.craft.gem.service.SocketOpenerService;

record GemRuntimeComponents(EmakiScheduling scheduling,
        YamlConfigLoader<AppConfig> appConfigLoader,
        LanguageAccess languageLoader,
        GemLoader gemLoader,
        GemItemLoader gemItemLoader,
        GuiTemplateLoader guiTemplateLoader,
        MessageAccess messageService,
        BootstrapAccess bootstrapService,
        GuiService guiService,
        ItemSourceAccess coreItemSourceAccess,
        GemAttributeBridge pdcAttributeGateway,
        GemItemMatcher itemMatcher,
        GemItemFactory itemFactory,
        GemSnapshotBuilder snapshotBuilder,
        GemPdcAttributeWriter pdcAttributeWriter,
        GemStateService stateService,
        GemEconomyService economyService,
        GemRerollSessionService rerollSessionService,
        GemActionCoordinator actionCoordinator,
        SocketOpenerService socketOpenerService,
        GemInlayService inlayService,
        GemExtractService extractService,
        GemGuiService gemGuiService,
        ChatInputService chatInputService,
        GemEditorModule editorModule,
        EditorHost editorService) implements RuntimeComponents {

    @Override
    public Map<Class<?>, Object> services() {
        return RuntimeComponents.services(
                RuntimeComponents.component(EmakiScheduling.class, scheduling),
                RuntimeComponents.component(YamlConfigLoader.class, appConfigLoader),
                RuntimeComponents.component(LanguageAccess.class, languageLoader),
                RuntimeComponents.component(GemLoader.class, gemLoader),
                RuntimeComponents.component(GemItemLoader.class, gemItemLoader),
                RuntimeComponents.component(GuiTemplateLoader.class, guiTemplateLoader),
                RuntimeComponents.component(MessageAccess.class, messageService),
                RuntimeComponents.component(BootstrapAccess.class, bootstrapService),
                RuntimeComponents.component(GuiService.class, guiService),
                RuntimeComponents.component(ItemSourceAccess.class, coreItemSourceAccess),
                RuntimeComponents.component(GemAttributeBridge.class, pdcAttributeGateway),
                RuntimeComponents.component(GemItemMatcher.class, itemMatcher),
                RuntimeComponents.component(GemItemFactory.class, itemFactory),
                RuntimeComponents.component(GemSnapshotBuilder.class, snapshotBuilder),
                RuntimeComponents.component(GemPdcAttributeWriter.class, pdcAttributeWriter),
                RuntimeComponents.component(GemStateService.class, stateService),
                RuntimeComponents.component(GemEconomyService.class, economyService),
                RuntimeComponents.component(GemRerollSessionService.class, rerollSessionService),
                RuntimeComponents.component(GemActionCoordinator.class, actionCoordinator),
                RuntimeComponents.component(SocketOpenerService.class, socketOpenerService),
                RuntimeComponents.component(GemInlayService.class, inlayService),
                RuntimeComponents.component(GemExtractService.class, extractService),
                RuntimeComponents.component(GemGuiService.class, gemGuiService)
        );
    }
}
