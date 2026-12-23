package emaki.jiuwu.craft.item.action;

import java.util.List;
import java.util.Map;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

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
import emaki.jiuwu.craft.corelib.api.math.Numbers;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.item.EmakiItemPlugin;

public final class ItemHeldItemStage implements CoreActionStage {

    public enum Operation {

        UPDATE("item_update", "将物品定义重新应用到目标的主手物品."),

        RERENDER("item_rerender", "重新渲染目标的主手物品."),

        REPAIR_AMOUNT("item_repair_amount", "按数量修复目标的主手物品."),

        DAMAGE("item_damage", "按数量损伤目标的主手物品."),

        SET_DAMAGE("item_set_damage", "设置目标主手物品的损伤值."),

        SET_DURABILITY("item_set_durability", "设置目标主手物品的剩余耐久.");

        private final String id;
        private final String description;

        Operation(String id, String description) {
            this.id = id;
            this.description = description;
        }

        public String id() {
            return id;
        }
    }

    private final EmakiItemPlugin plugin;
    private final Operation operation;

    public ItemHeldItemStage(@NotNull EmakiItemPlugin plugin, @NotNull Operation operation) {
        this.plugin = plugin;
        this.operation = operation;
    }

    @Override
    public @NotNull String id() {
        return operation.id;
    }

    @Override
    public @NotNull String description() {
        return operation.description;
    }

    @Override
    public @NotNull String category() {
        return "item";
    }

    @Override
    public @NotNull List<CoreStageParameter> parameters() {
        return switch (operation) {
            case UPDATE, RERENDER -> List.of();
            case REPAIR_AMOUNT, DAMAGE -> List.of(CoreStageParameter.required("amount",
                    CoreStageParameterType.INTEGER, "损伤点数"));
            case SET_DAMAGE, SET_DURABILITY -> List.of(CoreStageParameter.required("value",
                    CoreStageParameterType.INTEGER, "目标损伤或耐久值"));
        };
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
        if (plugin.repairService() == null) {

            return CoreActionOutcome.failure(CoreActionFailureKind.MISSING_CONTEXT,
                    "action.stage.item.service_unavailable");
        }
        Player target = player(context.currentTarget());
        if (target == null) {
            return CoreActionOutcome.skipped("action.stage.common.not_player");
        }
        ItemStack original = target.getInventory().getItemInMainHand();
        if (original == null || original.getType().isAir()) {
            return CoreActionOutcome.skipped("action.stage.item.empty_hand");
        }
        DebugLoggerAccess debugLogger = actionDebug(target);
        int damageBefore = debugLogger == null ? 0 : plugin.repairService().currentDamage(original);
        ItemStack updated = apply(original, arguments);
        if (updated == null || updated.getType().isAir()) {
            return CoreActionOutcome.failure(CoreActionFailureKind.INTERNAL_ERROR,
                    "action.stage.item.no_result");
        }
        boolean changed = updated != original;
        if (changed) {
            target.getInventory().setItemInMainHand(updated);
        }
        logDurability(debugLogger, target, arguments, damageBefore, updated, changed);
        return CoreActionOutcome.success(Map.of(
                "changed", changed,
                "damage", plugin.repairService().currentDamage(updated),
                "max_damage", plugin.repairService().maxDamage(updated)));
    }

    private ItemStack apply(ItemStack original, CoreResolvedArguments arguments) {
        return switch (operation) {
            case UPDATE -> plugin.updateService() == null ? null : plugin.updateService().forceUpdate(original);
            case RERENDER -> plugin.coreLib() == null || plugin.coreLib().itemAssemblyService() == null
                    ? null
                    : plugin.coreLib().itemAssemblyService().rebuild(original);
            case REPAIR_AMOUNT -> repair(original, arguments.getInt("amount", 0));
            case DAMAGE -> damage(original, arguments.getInt("amount", 0));
            case SET_DAMAGE -> setDamage(original, arguments.getInt("value", 0));
            case SET_DURABILITY -> setDurability(original, arguments.getInt("value", 0));
        };
    }

    private ItemStack repair(ItemStack itemStack, int amount) {
        plugin.repairService().applyRepair(itemStack, Math.max(0, amount));
        return itemStack;
    }

    private ItemStack damage(ItemStack itemStack, int amount) {
        return setDamage(itemStack, plugin.repairService().currentDamage(itemStack) + Math.max(0, amount));
    }

    private ItemStack setDurability(ItemStack itemStack, int durability) {
        int maxDamage = plugin.repairService().maxDamage(itemStack);
        if (maxDamage <= 0) {
            return itemStack;
        }
        return setDamage(itemStack, maxDamage - Math.max(0, durability));
    }

    private ItemStack setDamage(ItemStack itemStack, int damage) {
        ItemMeta meta = itemStack == null ? null : itemStack.getItemMeta();
        if (!(meta instanceof Damageable damageable)) {
            return itemStack;
        }
        int maxDamage = plugin.repairService().maxDamage(itemStack);
        int clamped = maxDamage <= 0 ? Math.max(0, damage) : Numbers.clamp(damage, 0, maxDamage);
        damageable.setDamage(clamped);
        itemStack.setItemMeta(meta);
        if (maxDamage <= 0 || clamped < maxDamage) {
            plugin.repairService().clearDisabled(itemStack);
        }
        return itemStack;
    }

    private DebugLoggerAccess actionDebug(Player target) {
        DebugLoggerAccess debugLogger = plugin.debugLogger();
        return debugLogger != null && debugLogger.shouldLog("action", target) ? debugLogger : null;
    }

    private void logDurability(DebugLoggerAccess debugLogger,
            Player target,
            CoreResolvedArguments arguments,
            int damageBefore,
            ItemStack updated,
            boolean writtenBack) {
        if (debugLogger == null) {
            return;
        }
        ItemStack stored = target.getInventory().getItemInMainHand();
        debugLogger.log("action", target, "action.durability",
                Map.of("operation", operation.id(),
                        "item", plugin.identifier().identify(updated),
                        "amount", Texts.toStringSafe(arguments.getInt("amount", 0)),
                        "damage_before", damageBefore,
                        "damage_after", plugin.repairService().currentDamage(updated),
                        "damage_stored", plugin.repairService().currentDamage(stored),
                        "max_damage", plugin.repairService().maxDamage(updated),
                        "written_back", writtenBack));
    }

    private static Player player(CoreActionSubject subject) {
        return subject != null && subject.entityOrNull() instanceof Player resolved ? resolved : null;
    }
}
