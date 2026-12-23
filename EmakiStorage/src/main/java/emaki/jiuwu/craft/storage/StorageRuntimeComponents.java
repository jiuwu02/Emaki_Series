package emaki.jiuwu.craft.storage;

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
import emaki.jiuwu.craft.storage.config.AppConfig;
import emaki.jiuwu.craft.storage.editor.StorageEditorModule;
import emaki.jiuwu.craft.storage.gui.StorageAmountFormatter;
import emaki.jiuwu.craft.storage.gui.StorageGuiService;
import emaki.jiuwu.craft.storage.gui.StorageLayoutResolver;
import emaki.jiuwu.craft.storage.log.StorageOperationLog;
import emaki.jiuwu.craft.storage.service.PlayerStorageStore;
import emaki.jiuwu.craft.storage.service.StorageCapacityService;
import emaki.jiuwu.craft.storage.service.StorageOverflowService;
import emaki.jiuwu.craft.storage.service.StorageSearchService;
import emaki.jiuwu.craft.storage.service.StorageSortService;
import emaki.jiuwu.craft.storage.service.StorageTextIndexer;
import emaki.jiuwu.craft.storage.service.StorageTransactionService;
import emaki.jiuwu.craft.storage.service.StorageUnlockService;

record StorageRuntimeComponents(YamlConfigLoader<AppConfig> appConfigLoader,
        LanguageAccess languageLoader,
        MessageAccess messageService,
        BootstrapAccess bootstrapService,
        EmakiScheduling scheduling,
        ThreadOwnership threadOwnership,
        GuiService guiService,
        GuiTemplateLoader guiTemplateLoader,
        ChatInputService chatInputService,
        StorageTextIndexer textIndexer,
        PlayerStorageStore dataStore,
        StorageOperationLog operationLog,
        StorageCapacityService capacityService,
        StorageTransactionService transactionService,
        StorageSearchService searchService,
        StorageSortService sortService,
        StorageOverflowService overflowService,
        StorageUnlockService unlockService,
        StorageLayoutResolver layoutResolver,
        StorageAmountFormatter amountFormatter,
        StorageGuiService storageGuiService,
        StorageEditorModule editorModule,
        EditorHost editorService) implements RuntimeComponents {

    @Override
    public Map<Class<?>, Object> services() {
        return RuntimeComponents.services(
                RuntimeComponents.component(YamlConfigLoader.class, appConfigLoader),
                RuntimeComponents.component(LanguageAccess.class, languageLoader),
                RuntimeComponents.component(MessageAccess.class, messageService),
                RuntimeComponents.component(BootstrapAccess.class, bootstrapService),
                RuntimeComponents.component(EmakiScheduling.class, scheduling),
                RuntimeComponents.component(ThreadOwnership.class, threadOwnership),
                RuntimeComponents.component(GuiService.class, guiService),
                RuntimeComponents.component(GuiTemplateLoader.class, guiTemplateLoader),
                RuntimeComponents.component(ChatInputService.class, chatInputService),
                RuntimeComponents.component(StorageTextIndexer.class, textIndexer),
                RuntimeComponents.component(PlayerStorageStore.class, dataStore),
                RuntimeComponents.component(StorageOperationLog.class, operationLog),
                RuntimeComponents.component(StorageCapacityService.class, capacityService),
                RuntimeComponents.component(StorageTransactionService.class, transactionService),
                RuntimeComponents.component(StorageSearchService.class, searchService),
                RuntimeComponents.component(StorageSortService.class, sortService),
                RuntimeComponents.component(StorageOverflowService.class, overflowService),
                RuntimeComponents.component(StorageUnlockService.class, unlockService),
                RuntimeComponents.component(StorageLayoutResolver.class, layoutResolver),
                RuntimeComponents.component(StorageAmountFormatter.class, amountFormatter),
                RuntimeComponents.component(StorageGuiService.class, storageGuiService)
        );
    }
}
