package emaki.jiuwu.craft.dungeon.state;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.trigger.CoreDeathContextProvider;
import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceRegistry;

public final class DungeonDeathContextProvider implements CoreDeathContextProvider {

    private final InstanceRegistry registry;
    private final PlayerStateService stateService;

    public DungeonDeathContextProvider(InstanceRegistry registry, PlayerStateService stateService) {
        this.registry = registry;
        this.stateService = stateService;
    }

    @Override
    public Map<String, String> deathVariables(UUID playerId) {
        Player player = Bukkit.getPlayer(playerId);
        if (player == null || player.getWorld() == null) {
            return Map.of();
        }
        DungeonInstance instance = registry.get(player.getWorld().getName());
        if (instance == null) {
            return Map.of();
        }
        Map<String, String> values = new LinkedHashMap<>();
        values.put(IN_DUNGEON, "true");
        values.put(DUNGEON_ID, instance.dungeonId());
        values.put(INSTANCE_ID, instance.instanceId());
        int remaining = stateService.remainingLives(instance.instanceId(), playerId);
        values.put(REMAINING_LIVES, remaining < 0 ? "" : String.valueOf(remaining));
        return values;
    }
}
