package emaki.jiuwu.craft.forge;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.ServicePriority;
import emaki.jiuwu.craft.corelib.api.CoreLibHost;
import emaki.jiuwu.craft.corelib.api.action.pipeline.ActionLineRunner;
import emaki.jiuwu.craft.corelib.api.async.AsyncFailures;
import emaki.jiuwu.craft.corelib.api.chat.ChatInputService;
import emaki.jiuwu.craft.corelib.api.command.PaperCommandAdapter;

import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.execution.ThreadOwnership;
import emaki.jiuwu.craft.corelib.api.bootstrap.BootstrapAccess;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckLifecycleSupport;
import emaki.jiuwu.craft.corelib.api.debug.DebugCommand;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.editor.EditorHost;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader;
import emaki.jiuwu.craft.corelib.api.gui.GuiService;
import emaki.jiuwu.craft.forge.integration.ForgeAttributeBridge;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.plugin.AbstractConfigurableEmakiPlugin;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.text.ConsoleOutputs;
import emaki.jiuwu.craft.corelib.api.text.MessageAccessProvider;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.forge.action.ForgeStageRegistrar;
import emaki.jiuwu.craft.forge.api.EmakiForgeApi;
import emaki.jiuwu.craft.forge.config.AppConfig;
import emaki.jiuwu.craft.forge.config.ForgeConfigPrecheckContributor;
import emaki.jiuwu.craft.forge.editor.ForgeEditorModule;
import emaki.jiuwu.craft.forge.loader.PlayerDataStore;
import emaki.jiuwu.craft.forge.loader.RecipeLoader;
import emaki.jiuwu.craft.forge.papi.ForgePlaceholderExpansion;
import emaki.jiuwu.craft.forge.service.ForgeGuiService;
import emaki.jiuwu.craft.forge.service.ForgeItemRefreshService;
import emaki.jiuwu.craft.forge.service.ForgeService;
import emaki.jiuwu.craft.forge.service.ItemIdentifierService;
import emaki.jiuwu.craft.forge.service.RecipeBookGuiService;
import emaki.jiuwu.craft.forge.apiimpl.DefaultEmakiForgeApi;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import java.util.logging.Level;

final class EmakiForgePluginDelegate {

    private final EmakiForgePlugin ownerRef;

    EmakiForgePluginDelegate(EmakiForgePlugin ownerRef) {
        this.ownerRef = ownerRef;
    }

    void registerCoreShutdownBarrier(CoreLibHost coreLibPlugin, CompletableFuture<Void> shutdownFuture) {
        if (coreLibPlugin == null) {
            LogTags.send(ownerRef, LogTag.SHUTDOWN, Level.WARNING, "shutdown.corelib_shutdown_barrier_unavailable");
            return;
        }
        try {
            if (!coreLibPlugin.registerDependentShutdown("forge", shutdownFuture)) {
                LogTags.send(ownerRef, LogTag.SHUTDOWN, Level.WARNING, "shutdown.corelib_shutdown_barrier_rejected");
            }
        } catch (Throwable throwable) {
            LogTags.send(ownerRef, LogTag.SHUTDOWN, Level.WARNING, "shutdown.corelib_shutdown_barrier_register_failed", Map.of("error", String.valueOf(throwable.getMessage())));
        }
    }

    void registerConfigPrecheckContributor() {
        ConfigPrecheckLifecycleSupport.register(new ForgeConfigPrecheckContributor(ownerRef));
    }



    CoreLibHost coreLib() {
        return EmakiCoreLibApi.requireService(CoreLibHost.class);
    }

    ChatInputService chatInputService() {
        return ownerRef.chatInputService;
    }

    ForgeEditorModule editorModule() {
        return ownerRef.editorModule;
    }

    EditorHost editorService() {
        return ownerRef.editorService;
    }

    DebugCommand debugCommand() {
        return ownerRef.debugCommand;
    }

    ForgeRuntimeMetrics runtimeMetrics() {
        return ownerRef.runtimeMetrics;
    }

    DebugLoggerAccess replacementDebugLogger(DebugLoggerAccess previous, LanguageAccess nextLanguageAccess) {
        DebugLoggerAccess replacement = ownerRef.buildDebugLogger(nextLanguageAccess);
        if (previous == null || !previous.isGlobalEnabled()) {
            return replacement;
        }
        if (previous.trackedPlayers().isEmpty() && previous.enabledModules().isEmpty()) {
            replacement.enableAll();
            return replacement;
        }
        previous.enabledModules().forEach(replacement::enableModule);
        previous.trackedPlayers().forEach(replacement::addPlayer);
        return replacement;
    }

}
