package emaki.jiuwu.craft.mobs.api.loot;

import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One mutable candidate roll from an EmakiMobs loot table extraction.
 *
 * <p>A roll carries the resolved item, the resolved amount and the entry's drop chance. Handlers of
 * {@code EmakiMobLootExtractEvent} may adjust all three fields before the chance test is applied;
 * after the event, each surviving roll is rolled against {@link #getChance()} and, when it passes,
 * added to the death drops with {@link #getAmount()} capped to the item's max stack size.
 */
public final class LootRoll {

    private ItemStack item;
    private int amount;
    private double chance;

    /**
     * Creates a candidate roll.
     *
     * @param item the resolved item, may be replaced by handlers
     * @param amount the resolved amount before stacking, must be positive
     * @param chance the entry drop chance in {@code [0, 1]}
     */
    public LootRoll(@Nullable ItemStack item, int amount, double chance) {
        this.item = item;
        this.amount = amount;
        this.chance = chance;
    }

    /** {@return the resolved item} */
    public @Nullable ItemStack getItem() {
        return item;
    }

    /**
     * Replaces the resolved item.
     *
     * @param item the new item, or {@code null} to suppress the roll
     */
    public void setItem(@Nullable ItemStack item) {
        this.item = item;
    }

    /** {@return the resolved amount} */
    public int getAmount() {
        return amount;
    }

    /**
     * Replaces the resolved amount; {@code 0} or negative suppresses the roll.
     *
     * @param amount the new amount
     */
    public void setAmount(int amount) {
        this.amount = amount;
    }

    /** {@return the drop chance in {@code [0, 1]}} */
    public double getChance() {
        return chance;
    }

    /**
     * Replaces the drop chance.
     *
     * @param chance the new chance; values above {@code 1} are treated as {@code 1}
     */
    public void setChance(double chance) {
        this.chance = chance;
    }
}
