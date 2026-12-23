package emaki.jiuwu.craft.corelib.api;

import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletionStage;

import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckService;
import emaki.jiuwu.craft.corelib.api.condition.ConditionTypeRegistry;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.action.pipeline.ActionEngine;
import emaki.jiuwu.craft.corelib.api.action.pipeline.ActionLineRunner;
import emaki.jiuwu.craft.corelib.api.assembly.EmakiItemAssemblyService;
import emaki.jiuwu.craft.corelib.api.async.AsyncFileAccess;
import emaki.jiuwu.craft.corelib.api.async.AsyncTaskScheduler;
import emaki.jiuwu.craft.corelib.api.dialog.DialogService;
import emaki.jiuwu.craft.corelib.api.display.TextDisplayService;
import emaki.jiuwu.craft.corelib.api.economy.EconomyManager;
import emaki.jiuwu.craft.corelib.api.event.EmakiEventBus;
import emaki.jiuwu.craft.corelib.api.execution.ThreadOwnership;
import emaki.jiuwu.craft.corelib.api.furniture.FurnitureBridge;
import emaki.jiuwu.craft.corelib.api.gui.GuiBackend;
import emaki.jiuwu.craft.corelib.api.integration.CraftEngineBlockBridge;
import emaki.jiuwu.craft.corelib.api.integration.CustomBlockBridge;
import emaki.jiuwu.craft.corelib.api.integration.MythicMobBridge;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.monitor.PerformanceMonitor;
import emaki.jiuwu.craft.corelib.api.pdc.PdcService;
import emaki.jiuwu.craft.corelib.api.placeholder.PlaceholderRegistry;
import emaki.jiuwu.craft.corelib.api.text.VanillaTranslationService;
import emaki.jiuwu.craft.corelib.api.yaml.AsyncYamlAccess;

/** API-facing host port exposed by the running CoreLib plugin. */
public interface CoreLibHost {

    static @Nullable CoreLibHost lookup() {
        try {
            return EmakiCoreLibApi.requireService(CoreLibHost.class);
        } catch (RuntimeException exception) {
            return null;
        }
    }

       <T> T getService(Class<T> type);

    AsyncTaskScheduler asyncTaskScheduler();

    PerformanceMonitor performanceMonitor();

    PlaceholderRegistry placeholderRegistry();

    GuiBackend guiBackend();

    EmakiItemAssemblyService itemAssemblyService();

    AsyncYamlAccess asyncYamlFiles();

    AsyncYamlAccess asyncYamlFiles(Plugin owner);

    EconomyManager economyManager();

    LanguageAccess languageLoader();

    AsyncFileAccess.FileScope asyncFileScope(Plugin owner);

    TextDisplayService textDisplayService();

    CraftEngineBlockBridge craftEngineBlockBridge();

    CustomBlockBridge itemsAdderBlockBridge();

    CustomBlockBridge nexoBlockBridge();

    CustomBlockBridge oraxenBlockBridge();

    EmakiEventBus eventBus();

    PdcService pdcService();

    MythicMobBridge mythicMobBridge();

    CoreLibConfig configModel();

    boolean registerDependentShutdown(String ownerKey, CompletionStage<?> shutdown);

    ActionEngine actionEngine();

    ThreadOwnership threadOwnership();

    VanillaTranslationService vanillaTranslationService();

    FurnitureBridge itemsAdderFurnitureBridge();

    FurnitureBridge oraxenFurnitureBridge();

    FurnitureBridge nexoFurnitureBridge();

    FurnitureBridge craftEngineFurnitureBridge();

    ActionLineRunner actionLineRunner(Plugin moduleOwner);

    ItemSourceAccess itemSourceService();

    MessageAccess messageService();

    ConfigPrecheckService configPrecheckService();

    ConditionTypeRegistry conditionTypeRegistry();

    DialogService dialogService();
}
