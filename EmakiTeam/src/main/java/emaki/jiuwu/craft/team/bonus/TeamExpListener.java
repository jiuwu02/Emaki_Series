package emaki.jiuwu.craft.team.bonus;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerExpChangeEvent;

public final class TeamExpListener implements Listener {

    private final BonusService bonuses;
    private final OneShotMarks marks;

    public TeamExpListener(BonusService bonuses, OneShotMarks marks) {
        this.bonuses = bonuses;
        this.marks = marks;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onExpChange(PlayerExpChangeEvent event) {
        Player player = event.getPlayer();
        if (player == null) {
            return;
        }
        BonusView view = bonuses.bonusFor(player.getUniqueId());
        if (view.isEmpty() || view.expMultiplier() == 1.0D) {
            return;
        }
        int amount = event.getAmount();
        if (amount <= 0) {
            return;
        }
        if (!marks.consume(player.getUniqueId(), amount)) {
            return;
        }
        long boosted = (long) Math.floor(amount * view.expMultiplier());
        if (view.expCapPerGain() > 0) {
            boosted = Math.min(boosted, view.expCapPerGain());
        }
        event.setAmount((int) Math.max(0L, Math.min(boosted, Integer.MAX_VALUE)));
    }
}
