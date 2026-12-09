package emaki.jiuwu.craft.skills.trigger;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerHandler;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerKind;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerSubscription;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.skills.log.SkillsLogTag;
import emaki.jiuwu.craft.skills.model.CastAttemptResult;
import emaki.jiuwu.craft.skills.model.SkillDefinition;
import emaki.jiuwu.craft.skills.model.UnlockedSkillEntry;
import emaki.jiuwu.craft.skills.service.CastAttemptService;
import emaki.jiuwu.craft.skills.service.PlayerSkillStateService;

public final class PassiveTriggerDispatcher {

    private final Plugin plugin;
    private final PlayerSkillStateService stateService;
    private final CastAttemptService castAttemptService;
    private final MessageService messageService;

    public PassiveTriggerDispatcher(Plugin plugin,
            PlayerSkillStateService stateService,
            CastAttemptService castAttemptService,
            MessageService messageService) {
        this.plugin = plugin;
        this.stateService = stateService;
        this.castAttemptService = castAttemptService;
        this.messageService = messageService;
    }

    public CoreTriggerSubscription subscribe(CoreTriggerKind kind) {
        return EmakiCoreLibApi.subscribeTrigger(plugin, kind.id(), false, this::dispatch);
    }

    public CompletableFuture<Boolean> dispatchCron(CoreTriggerHandler.CoreTriggerContext context) {
        return dispatch(context);
    }

    private CompletableFuture<Boolean> dispatch(CoreTriggerHandler.CoreTriggerContext context) {
        if (context.playerId() == null) {
            return CompletableFuture.completedFuture(Boolean.FALSE);
        }
        String triggerId = context.triggerId();
        Map<String, SkillDefinition> candidates = stateService.passiveSkillCandidates(triggerId);
        if (candidates.isEmpty()) {
            return CompletableFuture.completedFuture(Boolean.FALSE);
        }
        Player player = Bukkit.getPlayer(context.playerId());
        if (player == null) {
            return CompletableFuture.completedFuture(Boolean.FALSE);
        }
        SkillTriggerContext invocation = SkillTriggerContext.of(context, player);
        List<UnlockedSkillEntry> unlocked = stateService.getUnlockedSkills(player);
        CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);
        for (UnlockedSkillEntry entry : unlocked) {
            SkillDefinition definition = candidates.get(Texts.normalizeId(entry.skillId()));
            if (definition == null) {
                continue;
            }
            chain = chain.thenCompose(_ -> castAttemptService.attemptPassiveCast(
                            player, triggerId, definition, invocation))
                    .thenAccept(result -> reportFailure(definition, triggerId, result));
        }
        return chain.handle((ignored, throwable) -> Boolean.FALSE);
    }

    private void reportFailure(SkillDefinition definition, String triggerId, CastAttemptResult result) {
        if (result == null || result.success() || messageService == null) {
            return;
        }
        messageService.warning(SkillsLogTag.CAST, "console.skill_cast_failed", Map.of(
                "skill", definition.id(),
                "trigger", triggerId,
                "kind", result.failureReason() == null ? "UNKNOWN" : result.failureReason().name(),
                "detail", Texts.toStringSafe(result.failureMessage())));
    }
}
