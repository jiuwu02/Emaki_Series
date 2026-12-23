package emaki.jiuwu.craft.attribute.action;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;

import org.bukkit.entity.LivingEntity;
import org.bukkit.event.entity.EntityDamageEvent;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.attribute.service.AttributeServiceFacade;
import emaki.jiuwu.craft.corelib.api.action.CoreActionExecutionTarget;
import emaki.jiuwu.craft.corelib.api.action.CoreActionFailureKind;
import emaki.jiuwu.craft.corelib.api.action.CoreActionOutcome;
import emaki.jiuwu.craft.corelib.api.action.CoreActionStage;
import emaki.jiuwu.craft.corelib.api.action.CoreActionSubject;
import emaki.jiuwu.craft.corelib.api.action.CoreResolvedArguments;
import emaki.jiuwu.craft.corelib.api.action.CoreStageContext;
import emaki.jiuwu.craft.corelib.api.action.CoreStageParameter;
import emaki.jiuwu.craft.corelib.api.action.CoreStageParameterType;
import emaki.jiuwu.craft.corelib.api.action.CoreStagePlanningContext;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetRequirement;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.log.LogTag;

public final class AttributeDamageStage implements CoreActionStage {

    private final AttributeServiceFacade attributeService;

    public AttributeDamageStage(@NotNull AttributeServiceFacade attributeService) {
        this.attributeService = attributeService;
    }

    @Override
    public @NotNull String id() {
        return "attribute_damage";
    }

    @Override
    public @NotNull String description() {
        return "对目标施加属性类型的自定义伤害.";
    }

    @Override
    public @NotNull String category() {
        return "attribute";
    }

    @Override
    public @NotNull List<CoreStageParameter> parameters() {
        return List.of(
                CoreStageParameter.required("amount", CoreStageParameterType.DOUBLE, "基础伤害"),
                CoreStageParameter.optional("type", CoreStageParameterType.STRING, "", "伤害类型 ID"),
                CoreStageParameter.optional("cause", CoreStageParameterType.STRING, "CUSTOM",
                        "Bukkit 伤害原因"),
                CoreStageParameter.optional("item_cooldown", CoreStageParameterType.BOOLEAN, "false",
                        "命中后是否让施法者手持物品进入冷却"));
    }

    @Override
    public @NotNull CoreTargetRequirement targetRequirement() {
        return CoreTargetRequirement.REQUIRED_ENTITY;
    }

    @Override
    public @NotNull CoreActionExecutionTarget executionTarget(@NotNull CoreStagePlanningContext context) {
        return CoreActionExecutionTarget.contextEntity();
    }

    @Override
    public @NotNull CoreActionOutcome execute(@NotNull CoreStageContext context,
            @NotNull CoreResolvedArguments arguments) {
        if (attributeService == null) {
            return CoreActionOutcome.failure(CoreActionFailureKind.MISSING_CONTEXT,
                    "action.stage.attribute.service_unavailable");
        }
        LivingEntity target = livingEntity(context.currentTarget());
        if (target == null) {
            return CoreActionOutcome.skipped("action.stage.common.not_living_entity");
        }
        String rawCause = arguments.getString("cause", "CUSTOM");
        EntityDamageEvent.DamageCause cause = parseCause(rawCause);
        if (cause == null) {
            return CoreActionOutcome.failure(CoreActionFailureKind.INVALID_CONFIG,
                    "action.stage.attribute.unknown_damage_cause", Map.of("cause", rawCause));
        }
        String damageTypeId = Texts.trim(arguments.getString("type"));
        if (damageTypeId.isEmpty()) {
            damageTypeId = attributeService.defaultDamageTypeId();
        }

        Map<String, Object> damageContext = new LinkedHashMap<>();
        damageContext.put("damage_cause", cause.name());
        damageContext.put("cause", cause.name());
        damageContext.put("action_id", id());
        damageContext.put("damage_type_id", damageTypeId);
        damageContext.put("item_cooldown", arguments.getBoolean("item_cooldown", false));
        attributeService.applyDamageAsync(caster(context), target, damageTypeId,
                arguments.getDouble("amount", 0D), damageContext)
                .whenComplete((applied, throwable) -> {
                    if (throwable == null || attributeService.plugin() == null) {
                        return;
                    }
                    LogTags.send(attributeService.plugin(), LogTag.ACTION, Level.FINE, "action.attribute_damage_failed", Map.of("stage", id(), "target", target.getUniqueId(), "error", throwable.getMessage() == null ? throwable.getClass().getSimpleName() : throwable.getMessage()));
                });
        return CoreActionOutcome.success(Map.of("damage_type", damageTypeId));
    }

    private static EntityDamageEvent.DamageCause parseCause(String raw) {
        if (Texts.isBlank(raw)) {
            return EntityDamageEvent.DamageCause.CUSTOM;
        }
        try {
            return EntityDamageEvent.DamageCause.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static LivingEntity livingEntity(CoreActionSubject subject) {
        return subject != null && subject.entityOrNull() instanceof LivingEntity resolved ? resolved : null;
    }

    private static LivingEntity caster(CoreStageContext context) {
        return context == null || context.caster() == null
                ? null
                : livingEntity(context.caster());
    }
}
