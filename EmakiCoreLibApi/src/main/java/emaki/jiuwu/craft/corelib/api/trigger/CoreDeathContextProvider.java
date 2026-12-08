package emaki.jiuwu.craft.corelib.api.trigger;

import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Supplies extra context for a player's death to the built-in {@code death} trigger
 *
 * <p>The built-in death trigger knows only what Bukkit reports. A plugin owning a richer notion of
 * "where the player died", such as a dungeon instance with a remaining-life count, registers a
 * provider so the same firing carries its variables too</p>
 *
 * <h2>Contract</h2>
 * <ul>
 *   <li>Called on the main thread, inside the {@code PlayerDeathEvent} handler, before subscribers run</li>
 *   <li>Must not block and must not touch the event; it only reads state and returns strings</li>
 *   <li>Returning an empty map, or {@code null}, leaves the base death variables unchanged</li>
 *   <li>Keys are used verbatim as pipeline variables, so they are part of the published contract</li>
 * </ul>
 *
 * <h2>Reserved keys</h2>
 * <p>{@code in_dungeon}, {@code dungeon_id}, {@code instance_id} and {@code remaining_lives} are
 * declared by {@link CoreTriggerKind#DEATH}. A provider that returns them overrides the empty
 * defaults; any other key is additive</p>
 *
 * @see CoreTriggerKind#DEATH
 */
@FunctionalInterface
public interface CoreDeathContextProvider {

    /** Variable key stating whether the player died inside a plugin-owned instance */
    String IN_DUNGEON = "in_dungeon";

    /** Variable key carrying the owning definition id, empty outside an instance */
    String DUNGEON_ID = "dungeon_id";

    /** Variable key carrying the running instance id, empty outside an instance */
    String INSTANCE_ID = "instance_id";

    /** Variable key carrying the remaining lives, empty outside an instance */
    String REMAINING_LIVES = "remaining_lives";

    /**
     * Contributes variables for one player death
     *
     * @param playerId the player who died
     * @return extra variables, or an empty map when this provider has nothing to add
     */
    @NotNull
    Map<String, String> deathVariables(@NotNull UUID playerId);
}
