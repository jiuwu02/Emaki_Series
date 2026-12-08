package emaki.jiuwu.craft.corelib.api.trigger;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.List;
import java.util.Set;

import org.jetbrains.annotations.NotNull;

/**
 * The built-in trigger kinds owned by EmakiCoreLib
 *
 * <p>This enum is the single declaration source for the built-in trigger surface: the bare id, the
 * display-name language key, the category, the mutual-exclusion set and the context variables the
 * trigger supplies. {@link TriggerIds} reads its constants from here, and the runtime registers one
 * {@code CoreActionTrigger} per value under the {@code emakicorelib:} namespace</p>
 *
 * <h2>Ids are permanent</h2>
 * <p>A bare id appears verbatim in server-owner configuration and in persisted player bindings, so it
 * is never renamed. Renaming one silently breaks every pipeline and every stored binding that names
 * it, and no data migration can recover the intent</p>
 *
 * @see TriggerIds
 */
public enum CoreTriggerKind {

    LEFT_CLICK("left_click", "trigger.left_click", CoreTriggerCategory.ACTIVE,
            List.of("shift_left_click"), List.of()),
    RIGHT_CLICK("right_click", "trigger.right_click", CoreTriggerCategory.ACTIVE,
            List.of("shift_right_click"), List.of()),
    SHIFT_LEFT_CLICK("shift_left_click", "trigger.shift_left_click", CoreTriggerCategory.ACTIVE,
            List.of("left_click"), List.of()),
    SHIFT_RIGHT_CLICK("shift_right_click", "trigger.shift_right_click", CoreTriggerCategory.ACTIVE,
            List.of("right_click"), List.of()),
    DROP_Q("drop_q", "trigger.drop_q", CoreTriggerCategory.ACTIVE,
            List.of(), List.of("item_id", "item_amount")),
    HOTBAR("hotbar", "trigger.hotbar", CoreTriggerCategory.ACTIVE,
            List.of(), List.of("slot")),
    LEFT_CLICK_AIR("left_click_air", "trigger.left_click_air", CoreTriggerCategory.ACTIVE,
            List.of("shift_left_click"), List.of()),
    RIGHT_CLICK_AIR("right_click_air", "trigger.right_click_air", CoreTriggerCategory.ACTIVE,
            List.of("shift_right_click"), List.of()),
    RIGHT_CLICK_BLOCK("right_click_block", "trigger.right_click_block", CoreTriggerCategory.ACTIVE,
            List.of("shift_right_click"), List.of("x", "y", "z", "world")),

    ATTACK("attack", "trigger.attack", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("target_uuid", "target_type", "damage", "cause")),
    DAMAGED("damaged", "trigger.damaged", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("damage", "cause")),
    DAMAGED_BY_ENTITY("damaged_by_entity", "trigger.damaged_by_entity", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("target_uuid", "target_type", "damage", "cause")),
    DEATH("death", "trigger.death", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("cause", "killer_uuid", "killer_type", "x", "y", "z", "world",
                    "in_dungeon", "dungeon_id", "instance_id", "remaining_lives")),
    LEFT_CLICK_ENTITY("left_click_entity", "trigger.left_click_entity", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("target_uuid", "target_type", "damage")),
    DAMAGE_DEALT("damage_dealt", "trigger.damage_dealt", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("target_uuid", "target_type", "damage")),
    KILL_ENTITY("kill_entity", "trigger.kill_entity", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("target_uuid", "target_type")),
    KILL_PLAYER("kill_player", "trigger.kill_player", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("target_uuid", "target_type")),
    SHOOT_BOW("shoot_bow", "trigger.shoot_bow", CoreTriggerCategory.PASSIVE,
            List.of(), List.of()),
    ARROW_HIT("arrow_hit", "trigger.arrow_hit", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("target_uuid", "target_type", "x", "y", "z")),
    ARROW_LAND("arrow_land", "trigger.arrow_land", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("target_uuid", "target_type", "x", "y", "z")),
    SHOOT_TRIDENT("shoot_trident", "trigger.shoot_trident", CoreTriggerCategory.PASSIVE,
            List.of(), List.of()),
    TRIDENT_HIT("trident_hit", "trigger.trident_hit", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("target_uuid", "target_type", "x", "y", "z")),
    TRIDENT_LAND("trident_land", "trigger.trident_land", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("target_uuid", "target_type", "x", "y", "z")),
    BREAK_BLOCK("break_block", "trigger.break_block", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("block_type", "x", "y", "z")),
    PLACE_BLOCK("place_block", "trigger.place_block", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("block_type", "x", "y", "z")),
    DROP_ITEM("drop_item", "trigger.drop_item", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("item_id", "item_amount")),
    SHIFT_DROP_ITEM("shift_drop_item", "trigger.shift_drop_item", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("item_id", "item_amount")),
    SWAP_ITEMS("swap_items", "trigger.swap_items", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("main_hand_id", "off_hand_id")),
    SHIFT_SWAP_ITEMS("shift_swap_items", "trigger.shift_swap_items", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("main_hand_id", "off_hand_id")),
    LOGIN("login", "trigger.login", CoreTriggerCategory.PASSIVE,
            List.of(), List.of()),
    SNEAK("sneak", "trigger.sneak", CoreTriggerCategory.PASSIVE,
            List.of(), List.of()),
    TELEPORT("teleport", "trigger.teleport", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("from_x", "from_y", "from_z", "to_x", "to_y", "to_z")),
    TIMER("timer", "trigger.timer", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("timer_index")),
    COMBO_ATTACK("combo_attack", "trigger.combo_attack", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("combo_count")),
    CONSUME("consume", "trigger.consume", CoreTriggerCategory.PASSIVE,
            List.of(), List.of("item_id", "item_amount"));

    /** Namespace reserved for the built-in triggers; no sub-plugin may register under it */
    public static final String NAMESPACE = "emakicorelib";

    /** Context variables every built-in trigger supplies, on top of its own list */
    public static final List<String> COMMON_VARIABLES = List.of("trigger", "trigger_id", "sneaking", "occurred_at");

    private final String id;
    private final String displayNameKey;
    private final CoreTriggerCategory category;
    private final Set<String> incompatibleWith;
    private final Set<String> providedVariables;

    CoreTriggerKind(String id,
            String displayNameKey,
            CoreTriggerCategory category,
            List<String> incompatibleWith,
            List<String> providedVariables) {
        this.id = id;
        this.displayNameKey = displayNameKey;
        this.category = category;
        this.incompatibleWith = Set.copyOf(incompatibleWith);
        Set<String> variables = new LinkedHashSet<>(List.of("trigger", "trigger_id", "sneaking", "occurred_at"));
        variables.addAll(providedVariables);
        this.providedVariables = Set.copyOf(variables);
    }

    /** {@return the bare trigger id, without the {@code emakicorelib:} namespace} */
    public @NotNull String id() {
        return id;
    }

    /** {@return the namespaced trigger id registered in the runtime registry} */
    public @NotNull String namespacedId() {
        return NAMESPACE + ":" + id;
    }

    /** {@return the language key holding this trigger's display name} */
    public @NotNull String displayNameKey() {
        return displayNameKey;
    }

    /** {@return whether this is a player-driven active trigger or a passive one} */
    public @NotNull CoreTriggerCategory category() {
        return category;
    }

    /** {@return bare ids of triggers that cannot be bound together with this one} */
    public @NotNull Set<String> incompatibleWith() {
        return incompatibleWith;
    }

    /** {@return every pipeline variable this trigger supplies, including the common ones} */
    public @NotNull Set<String> providedVariables() {
        return providedVariables;
    }

    /** {@return whether this trigger's original Bukkit event may be cancelled by a subscriber} */
    public boolean cancelable() {
        return category == CoreTriggerCategory.ACTIVE;
    }

    /** Resolves a bare id to its kind
     * @param bareId bare trigger id, matched case-insensitively
     * @return the kind, or {@code null} when the id is not built in
     */
    public static CoreTriggerKind byId(String bareId) {
        if (bareId == null) {
            return null;
        }
        String normalized = bareId.trim().toLowerCase(Locale.ROOT);
        for (CoreTriggerKind kind : values()) {
            if (kind.id.equals(normalized)) {
                return kind;
            }
        }
        return null;
    }
}
