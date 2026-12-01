package emaki.jiuwu.craft.team.bonus;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import emaki.jiuwu.craft.level.api.event.PlayerExpGainEvent;

public final class TeamLevelExpListener implements Listener {

    private final BonusService bonuses;
    private final OneShotMarks marks;

    public TeamLevelExpListener(BonusService bonuses, OneShotMarks marks) {
        this.bonuses = bonuses;
        this.marks = marks;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onGain(PlayerExpGainEvent event) {
        Player player = event.getPlayer();
        if (player == null) {
            return;
        }
        BonusView view = bonuses.bonusFor(player.getUniqueId());
        if (view.isEmpty() || view.expMultiplier() == 1.0D) {
            return;
        }
        double amount = event.getAmount();
        if (amount <= 0.0D) {
            return;
        }
        if (!marks.consume(player.getUniqueId(), amount)) {
            return;
        }
        double boosted = amount * view.expMultiplier();
        if (view.expCapPerGain() > 0) {
            boosted = Math.min(boosted, view.expCapPerGain());
        }
        event.setAmount(boosted);
    }
}
