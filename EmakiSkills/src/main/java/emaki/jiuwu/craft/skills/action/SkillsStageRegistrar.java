package emaki.jiuwu.craft.skills.action;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.action.CoreActionStage;
import emaki.jiuwu.craft.corelib.api.action.CoreStageRegistration;
import emaki.jiuwu.craft.corelib.api.diagnostics.CoreDiagnosticRegistration;
import emaki.jiuwu.craft.skills.EmakiSkillsPlugin;
import emaki.jiuwu.craft.corelib.api.log.LogTag;

public final class SkillsStageRegistrar {

    private final EmakiSkillsPlugin plugin;
    private final List<CoreStageRegistration> handles = new ArrayList<>();
    private CoreDiagnosticRegistration diagnostics;

    public SkillsStageRegistrar(EmakiSkillsPlugin plugin) {
        this.plugin = plugin;
    }

    public void register() {
        closeHandles();
        diagnostics = EmakiCoreLibApi.registerDiagnosticMessages(plugin,
                (key, replacements) -> plugin.messageService().messageOrFallback(key, replacements, null));
        for (CoreActionStage stage : stages()) {
            CoreStageRegistration registration = EmakiCoreLibApi.registerActionStage(plugin, stage);
            if (registration.successful()) {
                handles.add(registration);
            } else {
                plugin.messageService().warning(LogTag.STARTUP, "console.stage_register_failed", Map.of(
                        "stage", stage.id(),
                        "reason", String.valueOf(registration.reasonKey())));
            }
        }
        EmakiCoreLibApi.onStageRegistryRebuilt(plugin, this::register);
    }

    public void unregister() {
        closeHandles();
    }

    private List<CoreActionStage> stages() {
        List<CoreActionStage> stages = new ArrayList<>();
        stages.add(new CastSkillStage(plugin));
        stages.add(new CastMythicSkillStage(plugin));
        for (SkillLevelStage.Operation operation : SkillLevelStage.Operation.values()) {
            stages.add(new SkillLevelStage(plugin, operation));
        }
        for (SkillSlotStage.Operation operation : SkillSlotStage.Operation.values()) {
            stages.add(new SkillSlotStage(plugin, operation));
        }
        for (SkillCooldownStage.Operation operation : SkillCooldownStage.Operation.values()) {
            stages.add(new SkillCooldownStage(plugin, operation));
        }
        for (SkillLearnStage.Operation operation : SkillLearnStage.Operation.values()) {
            stages.add(new SkillLearnStage(plugin, operation));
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
