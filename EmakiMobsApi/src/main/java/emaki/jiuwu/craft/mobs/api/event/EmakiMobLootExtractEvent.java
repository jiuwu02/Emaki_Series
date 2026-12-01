package emaki.jiuwu.craft.mobs.api.event;

import java.util.List;

import org.bukkit.entity.LivingEntity;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import emaki.jiuwu.craft.mobs.api.loot.LootRoll;

/**
 * Fired once per managed mob death after the loot table candidates are extracted and before each
 * candidate's chance test is applied.
 *
 * <p>Handlers may mutate the rolls (item, amount and chance) to take over drop post-processing at
 * the extraction stage. The rolls are then rolled against their (possibly adjusted) chance and the
 * survivors are added to the death drops. This event is fired only when the mob has configured loot
 * pools with at least one resolved candidate.
 *
 * <p>The event is fired synchronously on the dying entity's owner thread. On Paper this is normally
 * the main server thread; on Folia it is the entity's region thread.
 */
public final class EmakiMobLootExtractEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final LivingEntity entity;
    private final String mobId;
    private final LivingEntity killer;
    private final List<LootRoll> rolls;

    /**
     * Creates a loot extraction event.
     *
     * @param entity the dying managed entity
     * @param mobId the loaded mob definition id
     * @param killer the Bukkit killer, or {@code null} when no living killer is available
     * @param rolls the mutable extracted candidate rolls
     */
    public EmakiMobLootExtractEvent(@NotNull LivingEntity entity,
                                    @NotNull String mobId,
                                    @Nullable LivingEntity killer,
                                    @NotNull List<LootRoll> rolls) {
        this.entity = entity;
        this.mobId = mobId;
        this.killer = killer;
        this.rolls = rolls;
    }

    /** {@return the dying managed entity} */
    public @NotNull LivingEntity getEntity() {
        return entity;
    }

    /** {@return the loaded mob definition id} */
    public @NotNull String getMobId() {
        return mobId;
    }

    /** {@return the Bukkit killer, or {@code null} when unavailable} */
    public @Nullable LivingEntity getKiller() {
        return killer;
    }

    /** {@return the mutable extracted candidate rolls} */
    public @NotNull List<LootRoll> getRolls() {
        return rolls;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    /** {@return the shared handler list for this event type} */
    public static @NotNull HandlerList getHandlerList() {
        return HANDLERS;
    }
}
