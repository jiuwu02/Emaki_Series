package emaki.jiuwu.craft.dungeon.flow;

import java.util.Map;
import java.util.UUID;

public final class EventIngressKeys {

    public static final String ZONE = "flow.zone";
    public static final String RANGE = "flow.range";
    public static final String BLOCK = "flow.block";
    public static final String ITEM = "flow.item";
    public static final String DEATH = "flow.death";
    public static final String MOB_DEATH = "flow.mob_death";
    public static final String ACTIVATE = "flow.activate";
    public static final String REDSTONE = "flow.redstone";
    public static final String PLAYER_STATE = "flow.player_state";
    public static final String CHEST = "flow.chest";
    public static final String SCRIPT_TRIGGER = "script.trigger";
    public static final String PLAYER_DAMAGE = "flow.player_damage";
    public static final String PLAYER_HEAL = "flow.player_heal";
    public static final String MOB_DAMAGE = "flow.mob_damage";
    public static final String MOB_DESPAWN = "flow.mob_despawn";
    public static final String ITEM_PICKUP = "flow.item_pickup";
    public static final String ITEM_DROP = "flow.item_drop";
    public static final String PLAYER_CHAT = "flow.player_chat";
    public static final String SCORE_UPDATE = "flow.score_update";
    public static final String POTION_EFFECT = "flow.potion_effect";
    public static final String INTERACT_ENTITY = "flow.interact_entity";

    public static final String KEY_PLAYER = "player";
    public static final String KEY_ENTITY = "entity";
    public static final String KEY_MOB_DEATH = "mobDeath";
    public static final String KEY_ATTACKER = "attacker";
    public static final String KEY_HEALER = "healer";
    public static final String KEY_DAMAGE = "damage";
    public static final String KEY_AMOUNT = "amount";
    public static final String KEY_CAUSE = "cause";
    public static final String KEY_CRITICAL = "isCritical";
    public static final String KEY_BLOCKED = "isBlocked";
    public static final String KEY_HEALTH_PERCENT = "healthPercent";
    public static final String KEY_MOB_ID = "mobId";
    public static final String KEY_SOURCE = "source";
    public static final String KEY_REASON = "reason";
    public static final String KEY_REMAINING_HEALTH = "remainingHealth";
    public static final String KEY_ITEM_ID = "itemId";
    public static final String KEY_CHANNEL = "channel";
    public static final String KEY_MESSAGE = "message";
    public static final String KEY_EFFECT_TYPE = "effectType";
    public static final String KEY_AMPLIFIER = "amplifier";
    public static final String KEY_DURATION = "duration";
    public static final String KEY_ENTITY_TYPE = "entityType";

    private EventIngressKeys() {
    }

    public static UUID player(Map<String, Object> payload) {
        return uuid(payload, KEY_PLAYER);
    }

    public static UUID entity(Map<String, Object> payload) {
        return uuid(payload, KEY_ENTITY);
    }

    private static UUID uuid(Map<String, Object> payload, String key) {
        if (payload == null) {
            return null;
        }
        Object value = payload.get(key);
        if (value instanceof UUID uuid) {
            return uuid;
        }
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(String.valueOf(value));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
