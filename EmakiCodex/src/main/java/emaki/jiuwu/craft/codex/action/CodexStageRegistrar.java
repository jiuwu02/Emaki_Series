package emaki.jiuwu.craft.codex.action;

import java.util.ArrayList;
import java.util.List;

import emaki.jiuwu.craft.codex.EmakiCodexPlugin;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.action.CoreActionStage;
import emaki.jiuwu.craft.corelib.api.action.CoreStageRegistration;
import emaki.jiuwu.craft.corelib.api.diagnostics.CoreDiagnosticRegistration;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceAccess;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import java.util.Map;
import java.util.logging.Level;

public final class CodexStageRegistrar {

    private final EmakiCodexPlugin plugin;
    private final ItemSourceAccess itemSourceService;
    private final List<CoreStageRegistration> handles = new ArrayList<>();
    private CoreDiagnosticRegistration diagnostics;

    public CodexStageRegistrar(EmakiCodexPlugin plugin, ItemSourceAccess itemSourceService) {
        this.plugin = plugin;
        this.itemSourceService = itemSourceService;
    }

    public void register() {
        closeHandles();
        diagnostics = EmakiCoreLibApi.registerDiagnosticMessages(plugin,
                (key, replacements) -> plugin.messageService().messageOrFallback(key, replacements, null));
        List<CoreActionStage> stages = new ArrayList<>();
        for (CodexAdvancementStage.Operation operation : CodexAdvancementStage.Operation.values()) {
            stages.add(new CodexAdvancementStage(plugin, operation));
        }
        stages.add(new ShowAchievementToastStage(plugin, itemSourceService));
        stages.add(new BroadcastAchievementStage(plugin));
        for (CoreActionStage stage : stages) {
            CoreStageRegistration registration = EmakiCoreLibApi.registerActionStage(plugin, stage);
            if (registration.successful()) {
                handles.add(registration);
            } else {
                LogTags.send(plugin, LogTag.STARTUP, Level.WARNING, "startup.pipeline_stage_registration_failed", Map.of("stage", stage.id(), "reason", registration.reasonKey()));
            }
        }
        EmakiCoreLibApi.onStageRegistryRebuilt(plugin, this::register);
    }

    public void unregister() {
        closeHandles();
    }

    private void closeHandles() {
        if (diagnostics != null) {
            diagnostics.close();
            diagnostics = null;
        }
        for (CoreStageRegistration handle : handles) {
            handle.close();
        }
        handles.clear();
    }
}
