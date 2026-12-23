package emaki.jiuwu.craft.corelib;
import emaki.jiuwu.craft.corelib.api.CoreLibConfig;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import emaki.jiuwu.craft.corelib.action.builtin.BuiltinStages;
import emaki.jiuwu.craft.corelib.api.condition.ConditionTypeRegistry;
import emaki.jiuwu.craft.corelib.api.action.pipeline.ActionEngine;
import emaki.jiuwu.craft.corelib.api.action.pipeline.ActionLineRunner;
import emaki.jiuwu.craft.corelib.api.action.pipeline.PipelineBatchRunner;
import emaki.jiuwu.craft.corelib.api.action.pipeline.RegistryPlaceholderBridge;
import emaki.jiuwu.craft.corelib.api.action.pipeline.compile.CompiledPipeline;
import emaki.jiuwu.craft.corelib.api.action.pipeline.exec.ConfiguredSequenceRepository;
import emaki.jiuwu.craft.corelib.api.action.pipeline.exec.PipelineTaskService;
import emaki.jiuwu.craft.corelib.api.action.pipeline.exec.RegistryStageInvoker;
import emaki.jiuwu.craft.corelib.api.action.pipeline.exec.SequenceRepository;
import emaki.jiuwu.craft.corelib.api.action.pipeline.exec.StageDispatcher;
import emaki.jiuwu.craft.corelib.api.action.pipeline.registry.RegistryStageResolver;
import emaki.jiuwu.craft.corelib.api.action.pipeline.registry.StageRebuildListeners;
import emaki.jiuwu.craft.corelib.api.action.pipeline.registry.StageRegistry;
import emaki.jiuwu.craft.corelib.api.action.pipeline.registry.TriggerRegistry;
import emaki.jiuwu.craft.corelib.api.action.select.ConfiguredSelectorRepository;
import emaki.jiuwu.craft.corelib.api.action.select.TargetConditionEvaluator;
import emaki.jiuwu.craft.corelib.api.action.select.TargetConditionRegistry;
import emaki.jiuwu.craft.corelib.api.action.select.TargetFactsReader;
import emaki.jiuwu.craft.corelib.api.action.select.TargetIdentityRegistry;
import emaki.jiuwu.craft.corelib.api.action.select.TargetSelectorServices;
import emaki.jiuwu.craft.corelib.animation.AnimationPlaybackService;
import emaki.jiuwu.craft.corelib.api.animation.AnimationRegistry;
import emaki.jiuwu.craft.corelib.api.dialog.CoreLibDialogs;
import emaki.jiuwu.craft.corelib.api.assembly.OperationTemplateRenderer;
import emaki.jiuwu.craft.corelib.api.dialog.DialogApiBridge;
import emaki.jiuwu.craft.corelib.api.dialog.DialogLoader;
import emaki.jiuwu.craft.corelib.api.dialog.DialogService;
import emaki.jiuwu.craft.corelib.api.display.DisplayRuntimeSettings;
import emaki.jiuwu.craft.corelib.display.DisplayServiceFactory;
import emaki.jiuwu.craft.corelib.api.display.ItemDisplayService;
import emaki.jiuwu.craft.corelib.api.display.TextDisplayService;
import emaki.jiuwu.craft.corelib.api.event.EmakiEventBus;
import emaki.jiuwu.craft.corelib.api.event.gameplay.GameplayEventPublisher;
import emaki.jiuwu.craft.corelib.api.gui.GuiBackend;
import emaki.jiuwu.craft.corelib.api.gui.GuiBackendRegistry;
import emaki.jiuwu.craft.corelib.api.gui.GuiClickThrottle;
import emaki.jiuwu.craft.corelib.api.gui.RegistryBackedGuiBackend;
import emaki.jiuwu.craft.corelib.gui.packet.PacketBackendInstaller;
import emaki.jiuwu.craft.corelib.script.GraalJsEngine;
import emaki.jiuwu.craft.corelib.script.bridge.CoreLibScriptsCoordinator;
import emaki.jiuwu.craft.corelib.api.text.VanillaLanguageDownloader;
import emaki.jiuwu.craft.corelib.api.text.VanillaTranslationService;
import emaki.jiuwu.craft.corelib.api.async.AsyncFailures;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckMessages;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckReport;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckService;
import emaki.jiuwu.craft.corelib.api.debug.ActionAuditLogger;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerProvider;
import emaki.jiuwu.craft.corelib.api.assembly.EmakiItemAssemblyService;
import emaki.jiuwu.craft.corelib.api.assembly.EmakiItemLayerCodecRegistry;
import emaki.jiuwu.craft.corelib.api.assembly.NamespaceRegistry;
import emaki.jiuwu.craft.corelib.api.async.AsyncFileService;
import emaki.jiuwu.craft.corelib.api.async.AsyncFileAccess;
import emaki.jiuwu.craft.corelib.api.async.AsyncTaskScheduler;
import emaki.jiuwu.craft.corelib.api.capability.ApiCapability;
import emaki.jiuwu.craft.corelib.api.capability.CapabilityRegistration;
import emaki.jiuwu.craft.corelib.api.capability.CapabilityRegistry;
import emaki.jiuwu.craft.corelib.api.readiness.ModuleReadinessRegistry;
import emaki.jiuwu.craft.corelib.command.CoreLibBasicCommand;
import emaki.jiuwu.craft.corelib.command.CoreLibCommandRouter;
import emaki.jiuwu.craft.corelib.api.economy.EconomyManager;
import emaki.jiuwu.craft.corelib.expression.ExpressionEngine;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.furniture.FurnitureBridge;
import emaki.jiuwu.craft.corelib.api.integration.CraftEngineBlockBridge;
import emaki.jiuwu.craft.corelib.apiimpl.DefaultEmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.integration.CraftEngineBlockBridgeProvider;
import emaki.jiuwu.craft.corelib.integration.furniture.CraftEngineFurnitureBridgeProvider;
import emaki.jiuwu.craft.corelib.integration.furniture.FurnitureEventRelay;
import emaki.jiuwu.craft.corelib.api.furniture.FurnitureEventAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.integration.furniture.ItemsAdderFurnitureBridgeProvider;
import emaki.jiuwu.craft.corelib.integration.furniture.NexoFurnitureBridgeProvider;
import emaki.jiuwu.craft.corelib.integration.furniture.OraxenFurnitureBridgeProvider;
import emaki.jiuwu.craft.corelib.api.integration.CustomBlockBridge;
import emaki.jiuwu.craft.corelib.integration.ItemsAdderBlockBridgeProvider;
import emaki.jiuwu.craft.corelib.api.integration.MythicMobBridge;
import emaki.jiuwu.craft.corelib.integration.MythicMobBridgeProvider;
import emaki.jiuwu.craft.corelib.api.integration.MythicTargetIdentityProvider;
import emaki.jiuwu.craft.corelib.integration.NexoBlockBridgeProvider;
import emaki.jiuwu.craft.corelib.integration.OraxenBlockBridgeProvider;
import emaki.jiuwu.craft.corelib.api.item.ConfiguredItemService;
import emaki.jiuwu.craft.corelib.api.item.ConfiguredItemAccess;
import emaki.jiuwu.craft.corelib.item.ItemSourceIntegrationCoordinator;
import emaki.jiuwu.craft.corelib.api.item.ItemSourceService;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceAccess;
import emaki.jiuwu.craft.corelib.api.item.MinecraftServerVersions;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.log.EmakiLog;
import emaki.jiuwu.craft.corelib.api.metrics.BStatsRegistration;
import emaki.jiuwu.craft.corelib.metrics.BStatsService;
import emaki.jiuwu.craft.corelib.api.monitor.PerformanceMonitor;
import emaki.jiuwu.craft.corelib.api.pdc.PdcService;
import emaki.jiuwu.craft.corelib.api.placeholder.ActionContextPlaceholderResolver;
import emaki.jiuwu.craft.corelib.api.placeholder.ActionInlineTokenResolver;
import emaki.jiuwu.craft.corelib.api.placeholder.PlaceholderApiResolver;
import emaki.jiuwu.craft.corelib.api.placeholder.PlaceholderRegistry;
import emaki.jiuwu.craft.corelib.api.execution.ExecutionBackendLoader;
import emaki.jiuwu.craft.corelib.api.execution.ExecutionDispatcher;
import emaki.jiuwu.craft.corelib.api.execution.ThreadOwnership;
import emaki.jiuwu.craft.corelib.api.runtime.CapabilityProbe;
import emaki.jiuwu.craft.corelib.api.runtime.CorePluginLifecycle;
import emaki.jiuwu.craft.corelib.api.service.EmakiServiceRegistry;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.corelib.api.text.ConsoleOutputs;
import emaki.jiuwu.craft.corelib.api.text.MessageAccessProvider;
import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.corelib.api.yaml.AsyncYamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.AsyncYamlAccess;
import emaki.jiuwu.craft.corelib.api.yaml.VersionedYamlFile;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import org.bukkit.Bukkit;
import java.util.logging.Level;

final class EmakiCoreLibPluginDelegate {

    private final EmakiCoreLibPlugin ownerRef;

    EmakiCoreLibPluginDelegate(EmakiCoreLibPlugin ownerRef) {
        this.ownerRef = ownerRef;
    }

    Logger getLogger() {
        return EmakiLog.of(ownerRef);
    }

    static EmakiCoreLibPlugin lookup() {
        Plugin plugin = Bukkit.getPluginManager().getPlugin(EmakiCoreLibPlugin.PLUGIN_NAME);
        if (plugin instanceof EmakiCoreLibPlugin coreLib) {
            return coreLib;
        }
        throw new IllegalStateException("插件 " + EmakiCoreLibPlugin.PLUGIN_NAME + " 未加载");
    }

    void onLoad() {

    }

    void shutdownBukkitComponents() {
        ownerRef.runShutdownStep("物品来源集成", () -> {
            if (ownerRef.itemSourceIntegrationCoordinator != null) {
                ownerRef.itemSourceIntegrationCoordinator.closeAfterBukkitUnregister();
                ownerRef.itemSourceIntegrationCoordinator = null;
            }
        });
        ownerRef.runShutdownStep("文本展示", () -> {
            if (ownerRef.textDisplayService != null) {
                ownerRef.textDisplayService.shutdown();
                ownerRef.textDisplayService = null;
            }
        });
        ownerRef.runShutdownStep("物品展示", () -> {
            if (ownerRef.itemDisplayService != null) {
                ownerRef.itemDisplayService.shutdown();
                ownerRef.itemDisplayService = null;
            }
        });
        ownerRef.runShutdownStep("菜单后端", () -> {
            if (ownerRef.guiBackendRegistry != null) {
                ownerRef.guiShutdownStage = ownerRef.guiBackendRegistry.shutdownAllAsync();
            }
        });
    }

    MessageAccess messageService() {
        return ownerRef.messageService;
    }

    <T> T getService(Class<T> type) {
        if (type == null) {
            return null;
        }
        Object service = ownerRef.serviceRegistry.get(type);
        return type.isInstance(service) ? type.cast(service) : null;
    }

    LanguageAccess languageLoader() {
        return ownerRef.languageLoader;
    }

    void replayStageRegistrations() {
        if (ownerRef.stageRebuildListeners.size() == 0) {
            return;
        }
        int replayed = ownerRef.stageRebuildListeners.notifyRebuilt(failure -> LogTags.send(ownerRef, LogTag.PIPELINE, Level.WARNING, "pipeline.stage_reregistration_failed", Map.of("plugin", failure.owner(), "error", failure.error())));
        LogTags.send(ownerRef, LogTag.PIPELINE, Level.INFO, "pipeline.stage_reregistration_replayed", Map.of("count", replayed));
    }

    void loadScriptsSafely() {
        try {
            if (ownerRef.scriptsCoordinator == null) {
                ownerRef.scriptsCoordinator = new CoreLibScriptsCoordinator(ownerRef);
            }
            ownerRef.scriptsCoordinator.loadFromConfig();
        } catch (Throwable throwable) {
            ownerRef.scriptsCoordinator = null;
            ownerRef.warnScriptsUnavailable(throwable);
        }
    }

    void closeScriptsSafely() {
        CoreLibScriptsCoordinator coordinator = ownerRef.scriptsCoordinator;
        ownerRef.scriptsCoordinator = null;
        if (coordinator == null) {
            return;
        }
        try {
            coordinator.close();
        } catch (Throwable throwable) {
            ownerRef.warnScriptsUnavailable(throwable);
        }
    }

    void warnScriptsUnavailable(Throwable throwable) {
        String reason = throwable.getMessage();
        String detail = throwable.getClass().getSimpleName()
                + (reason == null || reason.isBlank() ? "" : (": " + reason));
        if (ownerRef.messageService != null) {
            ownerRef.messageService.warning(LogTag.SCRIPT, "console.scripts.engine_unavailable", Map.of("reason", detail));
            return;
        }
        LogTags.send(ownerRef, LogTag.SCRIPT, Level.WARNING, "script.extension_unavailable", Map.of("error", throwable));
    }

    void logPrecheckReport(ConfigPrecheckReport report) {
        ConfigPrecheckMessages.logReport(ownerRef.messageService, "corelib", report);
    }

    void registerPublicApiService() {
        if (ownerRef.coreLibApiBridge == null) {
            ownerRef.coreLibApiBridge = new DefaultEmakiCoreLibApi(ownerRef);
        }
        if (ownerRef.dialogService != null) {
            if (ownerRef.dialogApiBridge == null) {
                ownerRef.dialogApiBridge = new DialogApiBridge(ownerRef.dialogService);
            }
            ownerRef.coreLibApiBridge.installDialogs(ownerRef.dialogApiBridge);
        }
        EmakiCoreLibApi.install(ownerRef.coreLibApiBridge);
    }

    void publishOwnCapabilities() {
        CapabilityRegistration registration = ownerRef.capabilityRegistry.publish(
                ownerRef,
                Set.of(ApiCapability.of("emakicorelib:itemsource_registry"))
        );
        if (!registration.successful()) {
            LogTags.send(ownerRef, LogTag.STARTUP, Level.WARNING, "startup.publish_capabilities_failed", Map.of("reason", registration.reasonKey()));
        }
    }

    BStatsRegistration registerBStats(JavaPlugin plugin, int pluginId) {
        if (ownerRef.bStatsService == null) {
            return BStatsRegistration.noop(plugin, pluginId);
        }
        return ownerRef.bStatsService.register(plugin, pluginId);
    }

    void logStartupAudit() {
        if (ownerRef.economyManager == null) {
            return;
        }
        for (String providerId : ownerRef.economyManager.availableProviderIds()) {
            ownerRef.messageService.info(LogTag.INTEGRATION, "console.economy_bridge_ready", Map.of("provider", providerId));
        }
        for (String blockProvider : new String[]{"CraftEngine", "ItemsAdder", "Nexo", "Oraxen"}) {
            if (ownerRef.getServer().getPluginManager().isPluginEnabled(blockProvider)) {
                ownerRef.messageService.info(LogTag.INTEGRATION, "console.block_source_bridge_ready", Map.of("provider", blockProvider));
            }
        }
    }

    Path dataPath(String first, String... more) {
        return ownerRef.getDataFolder().toPath().resolve(Path.of(first, more));
    }

    void registerCommandHandler() {
        ownerRef.commandRouter = new CoreLibCommandRouter(ownerRef, EmakiCoreLibApi.scheduling());

        ownerRef.registerCommand(
                "ecorelib",
                "EmakiCoreLib 命令",
                List.of("ecl"),
                new CoreLibBasicCommand(ownerRef.commandRouter)
        );
    }

    void runShutdownStep(String name, Runnable step) {
        try {
            step.run();
        } catch (Throwable throwable) {
            LogTags.send(ownerRef, LogTag.SHUTDOWN, Level.WARNING, "shutdown.step_failed", Map.of("name", name, "error", AsyncFailures.describe(throwable)));
        }
    }

    void ensureBundledFile(String relativePath) {
        File target = new File(ownerRef.getDataFolder(), relativePath);
        try {
            boolean copied = YamlFiles.copyResourceIfMissing(ownerRef, relativePath, target);
            if (!copied && !target.exists()) {
                if (ownerRef.messageService != null) {
                    ownerRef.messageService.warning(LogTag.LOADER, "loader.bundled_resource_missing", Map.of(
                            "type", "资源",
                            "path", target.getPath(),
                            "resource", relativePath
                    ));
                } else {
                    LogTags.send(ownerRef, LogTag.LOADER, Level.WARNING, "loader.bundled_resource_release_missing", Map.of("resource", relativePath));
                }
            }
        } catch (Exception exception) {
            if (ownerRef.messageService != null) {
                ownerRef.messageService.warning(LogTag.LOADER, "loader.bundled_resource_write_failed", Map.of(
                        "path", target.getPath(),
                        "error", String.valueOf(exception.getMessage())
                ));
            } else {
                LogTags.send(ownerRef, LogTag.LOADER, Level.WARNING, "loader.bundled_resource_release_write_failed", Map.of("resource", relativePath, "error", exception.getMessage()));
            }
        }
    }

    CoreLibConfig loadConfigModel() {
        try {
            File file = new File(ownerRef.getDataFolder(), "config.yml");
            VersionedYamlFile versionedFile = YamlFiles.pollStartupCache(file);
            if (versionedFile != null) {
                ownerRef.logVersionUpdate("config.yml", versionedFile);
                return CoreLibConfig.fromConfig(versionedFile.root());
            }
            YamlConfigLoader<CoreLibConfig> loader = new YamlConfigLoader<>(
                    ownerRef,
                    "config.yml",
                    "config.yml",
                    CoreLibConfig::defaults,
                    CoreLibConfig::fromConfig,
                    "console.action_config_load_failed",
                    "version");
            return loader.load();
        } catch (Exception exception) {
            if (ownerRef.messageService != null) {
                ownerRef.messageService.warning(LogTag.CONFIG, "console.action_config_load_failed", Map.of(
                        "error", String.valueOf(exception.getMessage())
                ));
            } else {
                LogTags.send(ownerRef, LogTag.CONFIG, Level.WARNING, "config.load_corelib_config_failed", Map.of("error", exception.getMessage()));
            }
            return CoreLibConfig.defaults();
        }
    }

    void logVersionUpdate(String relativePath, VersionedYamlFile versionedFile) {
        if (versionedFile == null || !versionedFile.versionUpdated()) {
            return;
        }
        if (ownerRef.messageService != null) {
            ownerRef.messageService.info(LogTag.LOADER, "console.versioned_file_updated", Map.of(
                    "path", relativePath,
                    "old_version", versionedFile.previousVersion().isBlank() ? "未知" : versionedFile.previousVersion(),
                    "new_version", versionedFile.updatedVersion()
            ));
        } else {
            LogTags.send(ownerRef, LogTag.CONFIG, Level.INFO, "config.versioned_file_updated", Map.of("path", relativePath, "old_version", (versionedFile.previousVersion().isBlank() ? "未知" : versionedFile.previousVersion()), "new_version", versionedFile.updatedVersion()));
        }
    }

    DialogService dialogService() {
        return ownerRef.dialogService;
    }

    TextDisplayService textDisplayService() {
        return ownerRef.textDisplayService;
    }

    CoreLibConfig configModel() {
        return ownerRef.configModel;
    }

    EmakiEventBus eventBus() {
        return ownerRef.eventBus;
    }

    PlaceholderRegistry placeholderRegistry() {
        return ownerRef.placeholderRegistry;
    }

    EconomyManager economyManager() {
        return ownerRef.economyManager;
    }

    StageRegistry stageRegistry() {
        return ownerRef.stageRegistry;
    }

    TriggerRegistry triggerRegistry() {
        return ownerRef.triggerRegistry;
    }

    StageRebuildListeners stageRebuildListeners() {
        return ownerRef.stageRebuildListeners;
    }

    CapabilityRegistry capabilityRegistry() {
        return ownerRef.capabilityRegistry;
    }

    ModuleReadinessRegistry moduleReadinessRegistry() {
        return ownerRef.moduleReadinessRegistry;
    }

    ConditionTypeRegistry conditionTypeRegistry() {
        return ownerRef.conditionTypeRegistry;
    }

    TargetConditionRegistry targetConditionRegistry() {
        return ownerRef.targetConditionRegistry;
    }

    TargetIdentityRegistry targetIdentityRegistry() {
        return ownerRef.targetIdentityRegistry;
    }

    void reportTargetIdentityFailure(String message) {
        LogTags.sendRaw(ownerRef, LogTag.INTEGRATION, Level.WARNING, message);
    }

    boolean contentReady() {
        return ownerRef.contentReady;
    }

    void logReadinessFailure(ModuleReadinessRegistry.Failure failure) {
        LogTags.send(ownerRef, LogTag.STARTUP, Level.WARNING, "startup.readiness_callback_failed", Map.of("plugin", failure.owner(), "module", failure.moduleName(), "error", failure.error()));
    }

    ActionEngine actionEngine() {
        return ownerRef.actionEngine;
    }

    PipelineTaskService pipelineTaskService() {
        return ownerRef.pipelineTaskService;
    }

    AnimationRegistry animationRegistry() {
        return ownerRef.animationRegistry;
    }

    AnimationPlaybackService animationPlaybackService() {
        return ownerRef.animationPlaybackService;
    }

    void buildSequenceRepository() {
        ownerRef.pipelineBatchRunner.invalidate();
        ActionEngine engine = ownerRef.actionEngine;
        if (engine == null) {
            ownerRef.sequenceRepository = ConfiguredSequenceRepository.empty();
            return;
        }
        ownerRef.sequenceRepository = ConfiguredSequenceRepository.build(ownerRef.configModel.actionTemplates(),
                (sequence, line, catalog) -> {
                    ActionEngine.Result result = engine.compile(line, null);
                    if (result.successful()) {
                        return result.pipeline();
                    }
                    String reason = result.diagnostics().isEmpty()
                            ? "未通过编译"
                            : ownerRef.messageService().renderFirstDiagnosticText(result.diagnostics());
                    LogTags.send(ownerRef, LogTag.PIPELINE, Level.WARNING, "pipeline.sequence_line_rejected", Map.of("sequence", sequence, "reason", reason, "line", line));
                    return null;
                });
        List<String> failed = ownerRef.sequenceRepository.failed();
        if (!failed.isEmpty()) {
            LogTags.send(ownerRef, LogTag.PIPELINE, Level.WARNING, "pipeline.sequence_unavailable", Map.of("failed", failed));
        }
        if (ownerRef.pipelineTaskService != null) {
            CoreLibConfig.LoopConfig loop = ownerRef.configModel.loopConfig();
            ownerRef.pipelineTaskService.configure(new PipelineTaskService.Limits(
                    ownerRef.configModel.pipelineConfig().maxRepeatTimes(),
                    loop == null ? 1L : Math.max(1L, loop.minSyncIntervalTicks()),
                    loop == null ? 200 : loop.maxActiveLoopsTotal(),
                    loop == null ? 10 : loop.maxActiveLoopsPerPlayer(),
                    loop == null ? 100 : loop.maxActiveLoopsPerPlugin(),
                    loop == null || loop.cancelPlayerLoopsOnQuit()));
        }
    }

    ConfigPrecheckService configPrecheckService() {
        return ownerRef.configPrecheckService;
    }

    AsyncTaskScheduler asyncTaskScheduler() {
        return ownerRef.asyncTaskScheduler;
    }

    PerformanceMonitor performanceMonitor() {
        return ownerRef.performanceMonitor;
    }

    GuiBackend guiBackend() {
        return ownerRef.guiBackend;
    }

    void registerPacketBackend() {
        try {
            PacketBackendInstaller.install(ownerRef, ownerRef.guiBackendRegistry, EmakiCoreLibApi.scheduling());
        } catch (LinkageError | RuntimeException exception) {
            LogTags.send(ownerRef, LogTag.GUI, Level.WARNING, "gui.packet_backend_registration_failed", Map.of("error", exception.getMessage()));
        }
    }

    AsyncYamlAccess asyncYamlFiles() {
        return ownerRef.asyncYamlFiles;
    }

    AsyncYamlAccess asyncYamlFiles(Plugin owner) {
        if (ownerRef.asyncFileService == null) {
            throw new IllegalStateException("异步文件服务不可用");
        }
        String ownerName = owner == null ? "anonymous" : owner.getName();
        return new AsyncYamlFiles(ownerRef.asyncFileService.openScope(ownerName));
    }

    AsyncFileAccess.FileScope asyncFileScope(Plugin owner) {
        if (ownerRef.asyncFileService == null) {
            throw new IllegalStateException("异步文件服务不可用");
        }
        String ownerName = owner == null ? "anonymous" : owner.getName();
        return ownerRef.asyncFileService.openScope(ownerName);
    }

    ExecutionDispatcher executionDispatcher() {
        return ownerRef.executionDispatcher;
    }

    ThreadOwnership threadOwnership() {
        return ownerRef.threadOwnership;
    }

    boolean registerDependentShutdown(String ownerKey, CompletionStage<?> shutdown) {
        CorePluginLifecycle lifecycle = ownerRef.corePluginLifecycle;
        return lifecycle != null && lifecycle.registerDependentShutdown(ownerKey, shutdown);
    }

    boolean registerDependentShutdownFuture(String ownerKey, Future<?> shutdown) {
        CorePluginLifecycle lifecycle = ownerRef.corePluginLifecycle;
        return lifecycle != null && lifecycle.registerDependentShutdownFuture(ownerKey, shutdown);
    }

    PdcService pdcService() {
        return ownerRef.pdcService;
    }

    VanillaTranslationService vanillaTranslationService() {
        return ownerRef.vanillaTranslationService;
    }

    void loadVanillaLanguageTableAsync(AsyncTaskScheduler scheduler) {
        CoreLibConfig currentConfig = ownerRef.configModel == null ? CoreLibConfig.defaults() : ownerRef.configModel;
        CoreLibConfig.VanillaLanguageConfig languageConfig = currentConfig.vanillaLanguageConfig();
        if (languageConfig == null || !languageConfig.enabled()) {
            return;
        }
        String locale = languageConfig.locale();
        String minecraftVersion = MinecraftServerVersions.currentServerVersion().trim();
        Path cacheDirectory = ownerRef.getDataFolder().toPath().resolve("lang-cache");
        scheduler.runAsync("corelib-vanilla-language", () -> {
            VanillaLanguageDownloader downloader =
                    new VanillaLanguageDownloader(ownerRef.getLogger(), cacheDirectory);
            Map<String, String> table = downloader.load(minecraftVersion, locale);
            if (table.isEmpty()) {
                LogTags.send(ownerRef, LogTag.TEXT, Level.INFO, "text.vanilla_table_unavailable", Map.of("lang", locale));
                return;
            }
            ownerRef.vanillaTranslationService.install(table);
            LogTags.send(ownerRef, LogTag.TEXT, Level.INFO, "text.vanilla_translations_loaded", Map.of("count", table.size(), "lang", locale));
        });
    }

    ItemSourceAccess itemSourceService() {
        return ownerRef.itemSourceService;
    }

    ConfiguredItemAccess configuredItemService() {
        return ownerRef.configuredItemService;
    }

    NamespaceRegistry namespaceRegistry() {
        return ownerRef.namespaceRegistry;
    }

    EmakiItemAssemblyService itemAssemblyService() {
        return ownerRef.itemAssemblyService;
    }

    CraftEngineBlockBridge craftEngineBlockBridge() {
        return ownerRef.craftEngineBlockBridge;
    }

    CustomBlockBridge itemsAdderBlockBridge() {
        return ownerRef.itemsAdderBlockBridge;
    }

    CustomBlockBridge nexoBlockBridge() {
        return ownerRef.nexoBlockBridge;
    }

    MythicMobBridge mythicMobBridge() {
        return ownerRef.mythicMobBridge;
    }

    CustomBlockBridge oraxenBlockBridge() {
        return ownerRef.oraxenBlockBridge;
    }

    FurnitureBridge craftEngineFurnitureBridge() {
        return ownerRef.craftEngineFurnitureBridge;
    }

    FurnitureBridge itemsAdderFurnitureBridge() {
        return ownerRef.itemsAdderFurnitureBridge;
    }

    FurnitureBridge nexoFurnitureBridge() {
        return ownerRef.nexoFurnitureBridge;
    }

    FurnitureBridge oraxenFurnitureBridge() {
        return ownerRef.oraxenFurnitureBridge;
    }

    FurnitureEventAccess furnitureEventRelay() {
        return ownerRef.furnitureEventRelay;
    }

    DebugLoggerAccess debugLogger() {
        return ownerRef.debugLogger;
    }

    <T> void registerService(Class<T> type, T service) {
        if (service != null) {
            ownerRef.serviceRegistry.put(type, service);
        }
    }

}
