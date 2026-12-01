package emaki.jiuwu.craft.team.integration;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;

import emaki.jiuwu.craft.mobs.api.event.EmakiMobLootExtractEvent;
import emaki.jiuwu.craft.mobs.api.loot.LootRoll;
import emaki.jiuwu.craft.team.bonus.BonusService;
import emaki.jiuwu.craft.team.bonus.BonusView;

final class EmakiMobsLootListener implements Listener {

    private final BonusService bonuses;

    EmakiMobsLootListener(BonusService bonuses) {
        this.bonuses = bonuses;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onExtract(EmakiMobLootExtractEvent event) {
        if (!(event.getKiller() instanceof Player player)) {
            return;
        }
        BonusView view = bonuses.bonusFor(player.getUniqueId());
        if (!view.emakimobsTakeover()) {
            return;
        }
        double multiplier = view.dropQuantityMultiplier()
                * view.dropMultipliers().getOrDefault("emakimobs", 1.0D);
        for (LootRoll roll : event.getRolls()) {
            ItemStack item = roll.getItem();
            if (item == null) {
                continue;
            }
            if (item.getMaxStackSize() > 1) {
                roll.setAmount(BonusService.scaleQuantity(roll.getAmount(), multiplier, view.dropMaxQuantity()));
            } else if (roll.getChance() < 1.0D && view.dropChanceBonus() > 0.0D) {
                roll.setChance(Math.min(1.0D, roll.getChance() + view.dropChanceBonus()));
            }
        }
    }
}
