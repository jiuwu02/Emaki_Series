package emaki.jiuwu.craft.skills.trigger;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerHandler;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerKind;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerSubscription;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.skills.model.BoundSkillTrigger;
import emaki.jiuwu.craft.skills.model.CastAttemptResult;
import emaki.jiuwu.craft.skills.model.PlayerSkillProfile;
import emaki.jiuwu.craft.skills.model.SkillDefinition;
import emaki.jiuwu.craft.skills.model.SkillSlotBinding;
import emaki.jiuwu.craft.skills.provider.EquipmentSkillCollector;
import emaki.jiuwu.craft.skills.service.CastAttemptService;
import emaki.jiuwu.craft.skills.service.CastModeService;
import emaki.jiuwu.craft.skills.service.PlayerSkillDataStore;
import emaki.jiuwu.craft.skills.service.PlayerSkillStateService;

public final class DefaultTriggerDispatcher {

    private final Plugin plugin;
    private final CastModeService castModeService;
    private final PlayerSkillDataStore dataStore;
    private final PlayerSkillStateService stateService;
    private final EquipmentSkillCollector equipmentCollector;
    private final CastAttemptService castAttemptService;
    private final MessageService messageService;
    private final EmakiScheduling scheduling;

    public DefaultTriggerDispatcher(Plugin plugin,
            CastModeService castModeService,
            PlayerSkillDataStore dataStore,
            PlayerSkillStateService stateService,
            EquipmentSkillCollector equipmentCollector,
            CastAttemptService castAttemptService,
            MessageService messageService,
            EmakiScheduling scheduling) {
        this.plugin = plugin;
        this.castModeService = castModeService;
        this.dataStore = dataStore;
        this.stateService = stateService;
        this.equipmentCollector = equipmentCollector;
        this.castAttemptService = castAttemptService;
        this.messageService = messageService;
        this.scheduling = scheduling;
    }

    public CoreTriggerSubscription subscribe(CoreTriggerKind kind) {
        return EmakiCoreLibApi.subscribeTrigger(plugin, kind.id(), true, this::dispatch);
    }

    private CompletableFuture<Boolean> dispatch(CoreTriggerHandler.CoreTriggerContext context) {
        if (context.playerId() == null) {
            return CompletableFuture.completedFuture(Boolean.FALSE);
        }
        Player player = Bukkit.getPlayer(context.playerId());
        if (player == null || !castModeService.isCastModeEnabled(player)) {
            return CompletableFuture.completedFuture(Boolean.FALSE);
        }
        String triggerId = context.triggerId();
        SkillTriggerContext invocation = SkillTriggerContext.of(context, player);
        SkillSlotBinding foundBinding = findBoundSlot(player, triggerId);
        final SkillSlotBinding binding = foundBinding != null && !foundBinding.isEmpty()
                ? foundBinding
                : null;
        List<BoundSkillTrigger> directBindings = equipmentCollector == null
                ? List.of()
                : equipmentCollector.collectBoundTriggers(player, triggerId);
        boolean hasDirectBinding = directBindings.stream().anyMatch(item -> item != null && item.valid());
        if (binding == null && !hasDirectBinding) {
            return CompletableFuture.completedFuture(Boolean.FALSE);
        }
        CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);
        if (binding != null) {
            chain = chain.thenCompose(_ -> castAttemptService.attemptCast(player, triggerId, binding, invocation))
                    .thenCompose(result -> reportFailureAsync(player, result));
        }
        for (BoundSkillTrigger directBinding : directBindings) {
            if (directBinding == null || !directBinding.valid()) {
                continue;
            }
            SkillDefinition definition = stateService == null
                    ? null
                    : stateService.getDefinition(directBinding.skillId());
            chain = chain.thenCompose(_ -> castAttemptService.attemptDirectCast(
                            player, directBinding.triggerId(), definition, invocation))
                    .thenCompose(result -> reportFailureAsync(player, result));
        }
        chain.handle((ignored, throwable) -> Boolean.TRUE);
        return CompletableFuture.completedFuture(Boolean.TRUE);
    }

    private CompletableFuture<Void> reportFailureAsync(Player player, CastAttemptResult result) {
        if (result == null || result.success()
                || result.failureMessage() == null || result.failureMessage().isBlank()) {
            return CompletableFuture.completedFuture(null);
        }
        CompletableFuture<Void> future = new CompletableFuture<>();
        try {
            scheduling.runForEntity(plugin, player, () -> {
                if (result != null && !result.success()
                        && result.failureMessage() != null
                        && !result.failureMessage().isBlank()) {
                    messageService.send(player, result.failureMessage(), result.replacements());
                }
                future.complete(null);
            }, () -> future.completeExceptionally(new RejectedExecutionException(
                    "技能触发器失败上报在执行前已退役.")));
        } catch (Throwable throwable) {
            future.completeExceptionally(throwable);
        }
        return future;
    }

    private SkillSlotBinding findBoundSlot(Player player, String triggerId) {
        PlayerSkillProfile profile = dataStore.get(player);
        return profile == null ? null : profile.findBindingByTrigger(triggerId);
    }
}
