package emaki.jiuwu.craft.team.service;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import emaki.jiuwu.craft.team.config.AppConfig;

public final class TeamChatService {

    private final Set<UUID> toggled = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> cooldownUntil = new ConcurrentHashMap<>();
    private final Supplier<AppConfig> config;

    public TeamChatService(Supplier<AppConfig> config) {
        this.config = config;
    }

    public boolean isToggled(UUID player) {
        return toggled.contains(player);
    }

    public boolean toggle(UUID player) {
        if (!toggled.remove(player)) {
            toggled.add(player);
            return true;
        }
        return false;
    }

    public void remove(UUID player) {
        toggled.remove(player);
        cooldownUntil.remove(player);
    }

    public boolean coolingDown(UUID player) {
        Long until = cooldownUntil.get(player);
        return until != null && System.currentTimeMillis() < until;
    }

    public void markCooldown(UUID player) {
        cooldownUntil.put(player, System.currentTimeMillis()
                + TimeUnit.SECONDS.toMillis(config.get().chat().cooldownSeconds()));
    }
}
