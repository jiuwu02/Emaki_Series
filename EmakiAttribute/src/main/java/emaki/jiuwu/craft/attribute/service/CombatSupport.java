package emaki.jiuwu.craft.attribute.service;

import java.util.concurrent.CompletableFuture;

import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;

import emaki.jiuwu.craft.attribute.EmakiAttributePlugin;
import emaki.jiuwu.craft.attribute.api.model.DamageContextVariables;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.debug.FailureRecorder;

public final class CombatSupport {

    private CombatSupport() {
    }

    public static DamageContextVariables baseContext(EntityDamageEvent event, LivingEntity target) {
        DamageContextVariables.Builder context = DamageContextVariables.builder();
        String cause = event.getCause().name();
        context.put("cause", cause);
        context.put("damage_cause", cause);
        context.put("damage_cause_id", cause);
        context.put("base_damage", event.getDamage());
        context.put("source_damage", event.getDamage());
        context.put("input_damage", event.getDamage());
        context.put("final_damage", event.getFinalDamage());
        context.put("target_uuid", target.getUniqueId().toString());
        context.put("target_type", target.getType().name());
        if (event instanceof EntityDamageByEntityEvent byEntityEvent) {
            context.put("damager_type", byEntityEvent.getDamager().getType().name());
            context.put("damager_uuid", byEntityEvent.getDamager().getUniqueId().toString());
        }
        return context.build();
    }

    @SuppressWarnings("deprecation")
    public static void neutralizeSyntheticMitigation(EntityDamageEvent event) {
        if (event == null) {
            return;
        }
        zeroSyntheticModifier(event, EntityDamageEvent.DamageModifier.INVULNERABILITY_REDUCTION);
        zeroSyntheticModifier(event, EntityDamageEvent.DamageModifier.HARD_HAT);
        zeroSyntheticModifier(event, EntityDamageEvent.DamageModifier.ARMOR);
        zeroSyntheticModifier(event, EntityDamageEvent.DamageModifier.RESISTANCE);
        zeroSyntheticModifier(event, EntityDamageEvent.DamageModifier.MAGIC);
        zeroSyntheticModifier(event, EntityDamageEvent.DamageModifier.FREEZING);
        zeroSyntheticModifier(event, EntityDamageEvent.DamageModifier.BLOCKING);
    }

    @SuppressWarnings("deprecation")
    private static void zeroSyntheticModifier(EntityDamageEvent event, EntityDamageEvent.DamageModifier modifier) {
        try {
            if (event.isApplicable(modifier)) {
                event.setDamage(modifier, 0D);
            }
        } catch (UnsupportedOperationException | IllegalArgumentException ignored) {
            FailureRecorder.recordIgnoredFailure("EmakiAttribute", "CombatSupport.java#1", ignored);
        }
    }

    public static CompletableFuture<Boolean> applyFallbackDamage(EmakiAttributePlugin plugin,
            EmakiScheduling scheduling,
            LivingEntity target,
            double damage,
            String dispatcherName) {
        if (target == null || damage <= 0D) {
            return CompletableFuture.completedFuture(false);
        }
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        try {
            EmakiScheduling sched = scheduling != null ? scheduling : plugin.scheduling();
            if (sched == null) {
                future.completeExceptionally(new IllegalStateException(
                        dispatcherName + " 伤害分派器不可用."));
                return future;
            }
            var scheduled = sched.runForEntity(
                    plugin,
                    target,
                    () -> {
                        if (!target.isValid() || target.isDead()) {
                            future.complete(false);
                            return;
                        }
                        try {
                            target.setNoDamageTicks(0);
                            target.damage(Math.max(0D, damage), DamageSource.builder(DamageType.GENERIC).build());
                            future.complete(true);
                        } catch (Throwable throwable) {
                            future.completeExceptionally(throwable);
                        }
                    },
                    () -> future.completeExceptionally(new IllegalStateException(
                            dispatcherName + " 伤害实体在执行前已退役"))
            );
            if (scheduled == null) {
                future.completeExceptionally(new IllegalStateException(
                        dispatcherName + " 伤害调度被拒绝."));
            }
        } catch (Throwable throwable) {
            future.completeExceptionally(throwable);
        }
        return future;
    }

    public static String rootCauseMessage(Throwable throwable) {
        Throwable current = throwable;
        while (current != null && current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        if (current == null || current.getMessage() == null || current.getMessage().isBlank()) {
            return "unknown";
        }
        return current.getMessage();
    }
}
