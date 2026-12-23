package emaki.jiuwu.craft.corelib;

import java.util.Map;

import emaki.jiuwu.craft.corelib.api.action.pipeline.exec.StageDispatcher;
import emaki.jiuwu.craft.corelib.api.assembly.EmakiItemAssemblyService;
import emaki.jiuwu.craft.corelib.api.async.AsyncFileService;
import emaki.jiuwu.craft.corelib.api.async.AsyncTaskScheduler;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckService;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.dialog.DialogService;
import emaki.jiuwu.craft.corelib.api.display.ItemDisplayService;
import emaki.jiuwu.craft.corelib.api.display.TextDisplayService;
import emaki.jiuwu.craft.corelib.api.event.gameplay.GameplayEventPublisher;
import emaki.jiuwu.craft.corelib.api.gui.GuiBackend;
import emaki.jiuwu.craft.corelib.api.gui.GuiBackendRegistry;
import emaki.jiuwu.craft.corelib.api.item.ConfiguredItemService;
import emaki.jiuwu.craft.corelib.api.item.ConfiguredItemAccess;
import emaki.jiuwu.craft.corelib.item.ItemSourceIntegrationCoordinator;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.loader.LanguageLoader;
import emaki.jiuwu.craft.corelib.metrics.BStatsService;
import emaki.jiuwu.craft.corelib.api.monitor.PerformanceMonitor;
import emaki.jiuwu.craft.corelib.api.runtime.CorePluginLifecycle;
import emaki.jiuwu.craft.corelib.api.runtime.RuntimeComponents;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.corelib.api.yaml.AsyncYamlFiles;

record CoreLibRuntimeComponents(LanguageLoader languageLoader,
        MessageService messageService,
        BStatsService bStatsService,
        DebugLoggerAccess debugLogger,
        ItemSourceIntegrationCoordinator itemSourceIntegrationCoordinator,
        ConfiguredItemService configuredItemService,
        ConfigPrecheckService configPrecheckService,
        StageDispatcher stageDispatcher,
        PerformanceMonitor performanceMonitor,
        AsyncTaskScheduler asyncTaskScheduler,
        AsyncFileService asyncFileService,
        AsyncYamlFiles asyncYamlFiles,
        CorePluginLifecycle corePluginLifecycle,
        GuiBackendRegistry guiBackendRegistry,
        GuiBackend guiBackend,
        EmakiItemAssemblyService itemAssemblyService,
        TextDisplayService textDisplayService,
        ItemDisplayService itemDisplayService,
        DialogService dialogService,
        GameplayEventPublisher gameplayEventPublisher) implements RuntimeComponents {

    @Override
    public Map<Class<?>, Object> services() {
        return RuntimeComponents.services(
                RuntimeComponents.component(LanguageAccess.class, languageLoader),
                RuntimeComponents.component(LanguageLoader.class, languageLoader),
                RuntimeComponents.component(MessageAccess.class, messageService),
                RuntimeComponents.component(MessageService.class, messageService),
                RuntimeComponents.component(BStatsService.class, bStatsService),
                RuntimeComponents.component(PerformanceMonitor.class, performanceMonitor),
                RuntimeComponents.component(AsyncTaskScheduler.class, asyncTaskScheduler),
                RuntimeComponents.component(AsyncFileService.class, asyncFileService),
                RuntimeComponents.component(AsyncYamlFiles.class, asyncYamlFiles),
                RuntimeComponents.component(CorePluginLifecycle.class, corePluginLifecycle),
                RuntimeComponents.component(ConfigPrecheckService.class, configPrecheckService),
                RuntimeComponents.component(ConfiguredItemService.class, configuredItemService),
                RuntimeComponents.component(ConfiguredItemAccess.class, configuredItemService),
                RuntimeComponents.component(EmakiItemAssemblyService.class, itemAssemblyService));
    }
}
