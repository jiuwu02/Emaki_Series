package emaki.jiuwu.craft.team.bonus;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import emaki.jiuwu.craft.team.config.AppConfig;

public final class CombatTracker implements Listener {

    private final Supplier<AppConfig> config;
    private final Map<UUID, Long> combatUntil = new ConcurrentHashMap<>();

    public CombatTracker(Supplier<AppConfig> config) {
        this.config = config;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        long duration = config.get().bonus().combatDurationSeconds();
        if (duration <= 0) {
            return;
        }
        long until = System.currentTimeMillis() + duration * 1000L;
        if (event.getDamager() instanceof Player damager) {
            combatUntil.put(damager.getUniqueId(), until);
        }
        if (event.getEntity() instanceof Player victim) {
            combatUntil.put(victim.getUniqueId(), until);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        combatUntil.remove(event.getPlayer().getUniqueId());
    }

    public boolean inCombat(UUID player) {
        Long until = combatUntil.get(player);
        return until != null && System.currentTimeMillis() < until;
    }

    public void clearCache() {
        combatUntil.clear();
    }
}
