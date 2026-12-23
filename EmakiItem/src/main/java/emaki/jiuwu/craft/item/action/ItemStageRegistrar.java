package emaki.jiuwu.craft.item.action;

import java.util.ArrayList;
import java.util.List;

import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.action.CoreActionGate;
import emaki.jiuwu.craft.corelib.api.action.CoreActionStage;
import emaki.jiuwu.craft.corelib.api.action.CoreStageRegistration;
import emaki.jiuwu.craft.corelib.api.diagnostics.CoreDiagnosticRegistration;
import emaki.jiuwu.craft.item.EmakiItemPlugin;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import java.util.Map;
import java.util.logging.Level;

public final class ItemStageRegistrar {

    private final EmakiItemPlugin plugin;
    private final List<CoreStageRegistration> handles = new ArrayList<>();
    private CoreDiagnosticRegistration diagnostics;

    public ItemStageRegistrar(EmakiItemPlugin plugin) {
        this.plugin = plugin;
    }

    public void register() {
        closeHandles();
        diagnostics = EmakiCoreLibApi.registerDiagnosticMessages(plugin,
                (key, replacements) -> plugin.messageService().messageOrFallback(key, replacements, null));
        for (CoreActionStage stage : stages()) {
            CoreStageRegistration registration = EmakiCoreLibApi.registerActionStage(plugin, stage);
            record(registration, stage.id());
        }
        ItemStateReadGate gate = new ItemStateReadGate(plugin.stateService());
        CoreStageRegistration gateRegistration = EmakiCoreLibApi.registerActionGate(plugin, gate);
        record(gateRegistration, gate.id());
        EmakiCoreLibApi.onStageRegistryRebuilt(plugin, this::register);
    }

    private void record(CoreStageRegistration registration, String id) {
        if (registration.successful()) {
            handles.add(registration);
        } else {
            LogTags.send(plugin, LogTag.STARTUP, Level.WARNING, "startup.pipeline_action_stage_registration_failed", Map.of("stage", id, "reason", registration.reasonKey()));
        }
    }

    public void unregister() {
        closeHandles();
    }

    private List<CoreActionStage> stages() {
        List<CoreActionStage> stages = new ArrayList<>();
        for (ItemHeldItemStage.Operation operation : ItemHeldItemStage.Operation.values()) {
            stages.add(new ItemHeldItemStage(plugin, operation));
        }
        for (ItemStateStage.Operation operation : ItemStateStage.Operation.values()) {
            stages.add(new ItemStateStage(plugin, plugin.stateService(), operation));
        }
        for (ItemComponentStage.Operation operation : ItemComponentStage.Operation.values()) {
            stages.add(new ItemComponentStage(plugin.componentInspector(), operation));
        }
        return List.copyOf(stages);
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
