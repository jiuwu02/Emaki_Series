package emaki.jiuwu.craft.level.action;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.action.CoreStageRegistration;
import emaki.jiuwu.craft.corelib.api.diagnostics.CoreDiagnosticRegistration;
import emaki.jiuwu.craft.level.EmakiLevelPlugin;
import emaki.jiuwu.craft.level.api.LevelOperationType;
import emaki.jiuwu.craft.corelib.api.log.LogTag;

public final class LevelStageRegistrar {

    private static final Map<LevelOperationType, String> STAGE_IDS = stageIds();

    private final EmakiLevelPlugin plugin;
    private final List<CoreStageRegistration> handles = new ArrayList<>();
    private CoreDiagnosticRegistration diagnostics;

    public LevelStageRegistrar(EmakiLevelPlugin plugin) {
        this.plugin = plugin;
    }

    private static Map<LevelOperationType, String> stageIds() {
        Map<LevelOperationType, String> ids = new LinkedHashMap<>();
        ids.put(LevelOperationType.ADD_EXP, "level_add_exp");
        ids.put(LevelOperationType.SET_EXP, "level_set_exp");
        ids.put(LevelOperationType.REMOVE_EXP, "level_remove_exp");
        ids.put(LevelOperationType.ADD_LEVEL, "level_add_level");
        ids.put(LevelOperationType.SET_LEVEL, "level_set_level");
        ids.put(LevelOperationType.REMOVE_LEVEL, "level_remove_level");
        ids.put(LevelOperationType.RESET, "level_reset");
        ids.put(LevelOperationType.LEVEL_UP, "level_up");
        return Map.copyOf(ids);
    }

    public void register() {
        closeHandles();
        diagnostics = EmakiCoreLibApi.registerDiagnosticMessages(plugin,
                (key, replacements) -> plugin.debugMessageService().messageOrFallback(key, replacements, null));
        STAGE_IDS.forEach((operation, id) -> {
            CoreStageRegistration registration = EmakiCoreLibApi.registerActionStage(
                    plugin, new LevelOperationStage(plugin, operation, id));
            if (registration.successful()) {
                handles.add(registration);
            } else {
                plugin.messages().warning(LogTag.REGISTRY, "console.stage_register_failed",
                        Map.of("stage", id, "reason", registration.reasonKey()));
            }
        });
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
