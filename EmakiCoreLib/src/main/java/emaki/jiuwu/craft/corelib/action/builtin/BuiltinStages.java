package emaki.jiuwu.craft.corelib.action.builtin;

import emaki.jiuwu.craft.corelib.api.action.pipeline.registry.RegisteredStage;

import emaki.jiuwu.craft.corelib.api.item.ItemSourceService;

import emaki.jiuwu.craft.corelib.api.debug.ActionAuditLogger;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import emaki.jiuwu.craft.corelib.api.action.builtin.gate.AfterGate;
import emaki.jiuwu.craft.corelib.api.action.builtin.gate.ChanceGate;
import emaki.jiuwu.craft.corelib.api.action.builtin.gate.CreateItemGate;
import emaki.jiuwu.craft.corelib.api.action.builtin.gate.DistanceFilterGate;
import emaki.jiuwu.craft.corelib.api.action.builtin.gate.EveryGate;
import emaki.jiuwu.craft.corelib.api.action.builtin.gate.FilterGate;
import emaki.jiuwu.craft.corelib.api.action.builtin.gate.KeepGate;
import emaki.jiuwu.craft.corelib.api.action.builtin.gate.LimitGate;
import emaki.jiuwu.craft.corelib.api.action.builtin.gate.SampleGate;
import emaki.jiuwu.craft.corelib.api.action.builtin.gate.SetGate;
import emaki.jiuwu.craft.corelib.api.action.builtin.gate.ShuffleGate;
import emaki.jiuwu.craft.corelib.api.action.builtin.gate.SortByGate;
import emaki.jiuwu.craft.corelib.api.action.builtin.gate.StopGate;
import emaki.jiuwu.craft.corelib.api.action.builtin.gate.WhereAllGate;
import emaki.jiuwu.craft.corelib.api.action.builtin.gate.WhereAnyGate;
import emaki.jiuwu.craft.corelib.api.action.builtin.gate.WhereGate;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.AtSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.AllPlayersSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.DroppedItemsSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.FactionMembersSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.HighestBlockSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.InheritedSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.LookingAtSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.NearbyPlayersSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.NearbySource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.OffsetSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.OpPlayersSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.OriginSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.PartySource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.PlayerByNameSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.PlayersByGameModeSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.PlayersInRegionSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.PlayersWithMaterialSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.RandomSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.RegionSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.RingSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.SelectSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.SelfSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.TriggerSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.VerticalOffsetBlockSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.source.WorldPlayersSource;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.BossBarHideStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.BossBarShowStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.BossBarStages;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.BreakBlockStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.BroadcastMessageStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.ClearItemStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.ClearPotionEffectsStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.DamageItemStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.DamageStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.DropItemStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.ExplosionStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.ExtinguishStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.FeedStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.TakeFoodStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.GiveExpStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.GiveItemStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.GiveMoneyStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.GivePotionEffectStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.HealStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.IgniteStage;
import emaki.jiuwu.craft.corelib.action.builtin.stage.JsComputeStage;
import emaki.jiuwu.craft.corelib.action.builtin.stage.JsEntityStage;
import emaki.jiuwu.craft.corelib.action.builtin.stage.JsLocationStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.KillEntityStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.PlaceBlockStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.PlaySoundStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.ProjectileStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.RemovePotionEffectStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.RepairItemStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.RunCommandAsConsoleStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.RunCommandAsOpStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.RunCommandAsPlayerStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SendActionBarStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SendItemStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SendMessageStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SendTitleStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetBlockStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetExpStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetHealthStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetItemStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetMoneyStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SpawnEntityStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SpawnParticleStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.AddScoreboardTagStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.AddVelocityStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.ClearInventoryStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.KnockbackStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.RemoveScoreboardTagStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.ResetTitleStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetAbsorptionStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetAiStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetArrowsInBodyStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetBedSpawnStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetCanPickupItemsStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetCollidableStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetCompassTargetStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetDifficultyStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetExpToLevelStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetFireTicksStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetFlySpeedStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetGameModeStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetGameRuleStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetGlowingStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetGravityStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetInvulnerableStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SendTitleFadeStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetItemCooldownStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetLevelStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetMaximumNoDamageTicksStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetNameStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetNameVisibleStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetNoDamageTicksStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetPersistentStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetRemainingAirStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetRemoveWhenFarAwayStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetRotationStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetSaturationStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetSilentStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetVelocityStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetVisibleByDefaultStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetWalkSpeedStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetWeatherStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetWorldSpawnStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SetWorldTimeStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.SpawnParticleAtStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.StartTaskStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.StopTaskStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.TakeExpStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.TakeItemStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.TakeMoneyStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.TeleportStage;
import emaki.jiuwu.craft.corelib.api.action.pipeline.exec.PipelineTaskService;
import emaki.jiuwu.craft.corelib.api.action.pipeline.registry.StageRegistry;
import emaki.jiuwu.craft.corelib.api.action.select.TargetSelectorServices;
import emaki.jiuwu.craft.corelib.api.action.CoreActionGate;
import emaki.jiuwu.craft.corelib.api.action.CoreActionSource;
import emaki.jiuwu.craft.corelib.api.action.CoreActionStage;
import emaki.jiuwu.craft.corelib.api.action.CoreStageRegistration;
import emaki.jiuwu.craft.corelib.api.integration.CraftEngineBlockBridge;
import emaki.jiuwu.craft.corelib.api.integration.CustomBlockBridge;
import emaki.jiuwu.craft.corelib.api.economy.EconomyManager;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;

public final class BuiltinStages {

    public static final int SOURCE_COUNT = 25;

    public static final int GATE_COUNT = 16;

    public static final int ACTION_COUNT = 90;

    private BuiltinStages() {
    }

    public static @NotNull Report registerAll(@NotNull StageRegistry registry,
            @Nullable Plugin owner,
            @Nullable EmakiScheduling scheduling,
            @Nullable EconomyManager economyManager,
            @Nullable ActionAuditLogger auditLogger,
            @Nullable ItemSourceService itemSourceService,
            @Nullable CraftEngineBlockBridge craftEngineBlockBridge,
            @Nullable CustomBlockBridge itemsAdderBlockBridge,
            @Nullable CustomBlockBridge nexoBlockBridge,
            @Nullable CustomBlockBridge oraxenBlockBridge,
            @Nullable PipelineTaskService taskService,
            @Nullable StartTaskStage.SequenceSource sequences,
            @NotNull TargetSelectorServices targetSelectors) {
        Objects.requireNonNull(registry, "registry");
        List<String> failures = new ArrayList<>();
        registerSources(registry, owner, targetSelectors, failures);
        registerGates(registry, owner, itemSourceService, targetSelectors, failures);
        ActionAuditLogger effectiveAuditLogger = auditLogger == null
                ? new ActionAuditLogger(null)
                : auditLogger;
        registerActions(registry, owner, scheduling, economyManager, effectiveAuditLogger,
                itemSourceService, craftEngineBlockBridge, itemsAdderBlockBridge, nexoBlockBridge,
                oraxenBlockBridge, taskService, sequences, failures);
        return new Report(List.copyOf(failures));
    }

    private static void registerSources(StageRegistry registry,
            Plugin owner,
            TargetSelectorServices targetSelectors,
            List<String> failures) {
        for (CoreActionSource source : List.of(
                new SelfSource(),
                new InheritedSource(),
                new TriggerSource(),
                new OriginSource(),
                new LookingAtSource(),
                new NearbySource(),
                new NearbyPlayersSource(),
                new OffsetSource(),
                new AtSource(),
                new PlayerByNameSource(),
                new SelectSource(targetSelectors.selectors(), targetSelectors.factsReader(),
                        targetSelectors.evaluator(), id -> sourceOf(registry, id)),
                new AllPlayersSource(),
                new WorldPlayersSource(),
                new RingSource(),
                new RegionSource(),
                new OpPlayersSource(),
                new RandomSource(),
                new FactionMembersSource(),
                new PartySource(),
                new DroppedItemsSource(),
                new HighestBlockSource(),
                new PlayersInRegionSource(),
                new VerticalOffsetBlockSource(),
                new PlayersByGameModeSource(),
                new PlayersWithMaterialSource())) {
            record(failures, source.id(), registry.registerSource(owner, source));
        }
    }

    private static CoreActionSource sourceOf(StageRegistry registry, String id) {
        RegisteredStage entry = registry.sources().lookup(id).entryOrNull();
        return entry != null && entry.stage() instanceof CoreActionSource source ? source : null;
    }

    private static void registerGates(StageRegistry registry,
            Plugin owner,
            ItemSourceService itemSourceService,
            TargetSelectorServices targetSelectors,
            List<String> failures) {
        for (CoreActionGate gate : List.of(
                new WhereGate(targetSelectors.factsReader()),
                new FilterGate(targetSelectors.factsReader(), targetSelectors.evaluator()),
                new ChanceGate(),
                new LimitGate(),
                new SortByGate(),
                new SetGate(),
                new KeepGate(),
                new StopGate(),
                new CreateItemGate(itemSourceService),
                new AfterGate(),
                new EveryGate(),
                new ShuffleGate(),
                new SampleGate(),
                new DistanceFilterGate(),
                new WhereAnyGate(targetSelectors.factsReader(), targetSelectors.evaluator()),
                new WhereAllGate(targetSelectors.factsReader(), targetSelectors.evaluator()))) {
            record(failures, gate.id(), registry.registerGate(owner, gate));
        }
    }

    private static void registerActions(StageRegistry registry,
            Plugin owner,
            EmakiScheduling scheduling,
            EconomyManager economyManager,
            ActionAuditLogger auditLogger,
            ItemSourceService itemSourceService,
            CraftEngineBlockBridge craftEngineBlockBridge,
            CustomBlockBridge itemsAdderBlockBridge,
            CustomBlockBridge nexoBlockBridge,
            CustomBlockBridge oraxenBlockBridge,
            PipelineTaskService taskService,
            StartTaskStage.SequenceSource sequences,
            List<String> failures) {
        for (CoreActionStage stage : actions(owner, scheduling, economyManager, auditLogger,
                itemSourceService, craftEngineBlockBridge, itemsAdderBlockBridge, nexoBlockBridge,
                oraxenBlockBridge, taskService, sequences)) {
            record(failures, stage.id(), registry.registerAction(owner, stage));
        }
    }

    private static List<CoreActionStage> actions(Plugin owner,
            EmakiScheduling scheduling,
            EconomyManager economyManager,
            ActionAuditLogger auditLogger,
            ItemSourceService itemSourceService,
            CraftEngineBlockBridge craftEngineBlockBridge,
            CustomBlockBridge itemsAdderBlockBridge,
            CustomBlockBridge nexoBlockBridge,
            CustomBlockBridge oraxenBlockBridge,
            PipelineTaskService taskService,
            StartTaskStage.SequenceSource sequences) {
        List<CoreActionStage> stages = new ArrayList<>(ACTION_COUNT);

        stages.add(new SendMessageStage());
        stages.add(new SendActionBarStage());
        stages.add(new SendTitleStage());
        stages.add(new BroadcastMessageStage());
        stages.add(new PlaySoundStage());
        stages.add(new SpawnParticleStage());
        stages.add(new BossBarShowStage());
        stages.add(new BossBarHideStage());

        stages.add(new HealStage(auditLogger));
        stages.add(new DamageStage(auditLogger));
        stages.add(new SetHealthStage(auditLogger));
        stages.add(new FeedStage(auditLogger));
        stages.add(new TakeFoodStage(auditLogger));
        stages.add(new IgniteStage());
        stages.add(new ExtinguishStage());
        stages.add(new KillEntityStage());
        stages.add(new ProjectileStage(
                scheduling, owner));

        stages.add(new GivePotionEffectStage());
        stages.add(new RemovePotionEffectStage());
        stages.add(new ClearPotionEffectsStage());

        stages.add(new SendItemStage());
        stages.add(new GiveItemStage(itemSourceService, auditLogger));
        stages.add(new SetItemStage(itemSourceService, auditLogger));
        stages.add(new ClearItemStage(itemSourceService, auditLogger));
        stages.add(new TakeItemStage(itemSourceService, auditLogger));
        stages.add(new DropItemStage(itemSourceService, auditLogger));
        stages.add(new RepairItemStage(auditLogger));
        stages.add(new DamageItemStage(auditLogger));
        stages.add(new PlaceBlockStage(itemSourceService,
                craftEngineBlockBridge, itemsAdderBlockBridge, nexoBlockBridge, oraxenBlockBridge));
        stages.add(new SetBlockStage());

        stages.add(new BreakBlockStage());
        stages.add(new ExplosionStage());
        stages.add(new SpawnEntityStage());

        stages.add(new TeleportStage());
        stages.add(new GiveMoneyStage(economyManager, auditLogger));
        stages.add(new TakeMoneyStage(economyManager, auditLogger));
        stages.add(new SetMoneyStage(economyManager, auditLogger));
        stages.add(new GiveExpStage(auditLogger));
        stages.add(new TakeExpStage(auditLogger));
        stages.add(new SetExpStage(auditLogger));

        stages.add(new RunCommandAsPlayerStage());
        stages.add(new RunCommandAsOpStage());
        stages.add(new RunCommandAsConsoleStage());

        stages.add(new StartTaskStage(
                taskService, sequences));
        stages.add(new StopTaskStage(taskService));

        stages.add(new JsComputeStage());
        stages.add(new JsEntityStage());
        stages.add(new JsLocationStage());

        stages.add(new SetNameStage());
        stages.add(new SetNameVisibleStage());
        stages.add(new SetGlowingStage());
        stages.add(new SetSilentStage());
        stages.add(new SetAiStage());
        stages.add(new SetInvulnerableStage());
        stages.add(new SetGravityStage());
        stages.add(new SetFireTicksStage());
        stages.add(new SetPersistentStage());
        stages.add(new SetCanPickupItemsStage());
        stages.add(new SetRemoveWhenFarAwayStage());
        stages.add(new SetVisibleByDefaultStage());
        stages.add(new AddScoreboardTagStage());
        stages.add(new RemoveScoreboardTagStage());
        stages.add(new SetAbsorptionStage());
        stages.add(new SetNoDamageTicksStage());
        stages.add(new SetMaximumNoDamageTicksStage());
        stages.add(new SetArrowsInBodyStage());
        stages.add(new SetRemainingAirStage());
        stages.add(new SendTitleFadeStage());
        stages.add(new SetCollidableStage());

        stages.add(new SetRotationStage());
        stages.add(new SetVelocityStage());
        stages.add(new AddVelocityStage());
        stages.add(new KnockbackStage());

        stages.add(new SetGameRuleStage());
        stages.add(new SetWorldTimeStage());
        stages.add(new SetWeatherStage());
        stages.add(new SetDifficultyStage());
        stages.add(new SetWorldSpawnStage());
        stages.add(new SpawnParticleAtStage());

        stages.add(new SetGameModeStage());
        stages.add(new SetSaturationStage());
        stages.add(new SetLevelStage());
        stages.add(new SetItemCooldownStage());
        stages.add(new ClearInventoryStage());
        stages.add(new SetBedSpawnStage());
        stages.add(new SetCompassTargetStage());
        stages.add(new SetWalkSpeedStage());
        stages.add(new SetFlySpeedStage());
        stages.add(new SetExpToLevelStage());
        stages.add(new ResetTitleStage());
        return List.copyOf(stages);
    }

    public static void shutdown() {
        BossBarStages.clearAll();
    }

    private static void record(List<String> failures, String id, CoreStageRegistration registration) {
        if (registration == null || !registration.successful()) {
            failures.add(id + ": " + (registration == null ? "no_registration" : registration.reasonKey()));
        }
    }

    public record Report(@NotNull List<String> failures) {

        public Report {
            failures = failures == null ? List.of() : List.copyOf(failures);
        }

        public boolean successful() {
            return failures.isEmpty();
        }
    }
}
