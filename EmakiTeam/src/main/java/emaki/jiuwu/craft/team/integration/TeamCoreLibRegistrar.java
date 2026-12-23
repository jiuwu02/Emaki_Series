package emaki.jiuwu.craft.team.integration;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.action.CoreActionSource;
import emaki.jiuwu.craft.corelib.api.action.CoreStageRebuildRegistration;
import emaki.jiuwu.craft.corelib.api.action.CoreStageRegistration;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetCondition;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetRegistration;
import emaki.jiuwu.craft.corelib.api.diagnostics.CoreDiagnosticRegistration;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;

final class TeamCoreLibRegistrar {

    private final Plugin owner;
    private final MessageAccess messages;
    private final List<CoreStageRegistration> sourceHandles = new ArrayList<>();
    private final List<CoreTargetRegistration> conditionHandles = new ArrayList<>();
    private CoreStageRebuildRegistration rebuildHandle;
    private CoreDiagnosticRegistration diagnostics;

    TeamCoreLibRegistrar(Plugin owner, MessageAccess messages) {
        this.owner = owner;
        this.messages = messages;
    }

    void register() {
        closeRegistrations();
        diagnostics = EmakiCoreLibApi.registerDiagnosticMessages(owner,
                (key, replacements) -> messages.messageOrFallback(key, replacements, null));
        for (CoreActionSource source : List.of(new TeamMembersSource(), new TeamMembersAllSource())) {
            CoreStageRegistration handle = EmakiCoreLibApi.registerActionSource(owner, source);
            if (handle.successful()) {
                sourceHandles.add(handle);
            } else {
                warn(source.id(), handle.reasonKey());
            }
        }
        for (CoreTargetCondition condition : List.of(new SameTeamCondition(), new NotSameTeamCondition(),
                new TeamMemberCondition(), new TeamLeaderCondition())) {
            CoreTargetRegistration handle = EmakiCoreLibApi.registerTargetCondition(owner, condition);
            if (handle.successful()) {
                conditionHandles.add(handle);
            } else {
                warn(condition.id(), handle.reasonKey());
            }
        }
    }

    void hookRebuild() {
        if (rebuildHandle != null && rebuildHandle.active()) {
            return;
        }
        rebuildHandle = EmakiCoreLibApi.addStageRegistryRebuildListener(owner, this::register);
        if (!rebuildHandle.active()) {
            warn("stage_rebuild_listener", "corelib_unavailable");
        }
    }

    void close() {
        closeRegistrations();
        if (rebuildHandle != null) {
            rebuildHandle.close();
            rebuildHandle = null;
        }
    }

    private void closeRegistrations() {
        if (diagnostics != null) {
            diagnostics.close();
            diagnostics = null;
        }
        for (CoreStageRegistration handle : sourceHandles) {
            handle.close();
        }
        sourceHandles.clear();
        for (CoreTargetRegistration handle : conditionHandles) {
            handle.close();
        }
        conditionHandles.clear();
    }

    private void warn(String id, String reason) {
        messages.warning(LogTag.INTEGRATION, "console.corelib_register_failed", Map.of("id", id, "reason", reason));
    }
}
