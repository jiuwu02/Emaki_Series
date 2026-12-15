package emaki.jiuwu.craft.dungeon.flow;

import java.util.Map;
import java.util.UUID;

public final class Facts {

    public static final String RANGE_PLAYERS = "range_players";
    public static final String RANGE_MOBS = "range_mobs";
    public static final String REGION_ENTERED = "region_entered";
    public static final String REGION_LEFT = "region_left";
    public static final String CLICK = "click";
    public static final String BLOCK_ACTIVATE = "block_activate";
    public static final String REDSTONE_LEVEL = "redstone_level";
    public static final String ITEM_INTERACTED = "item_interacted";
    public static final String PLAYER_STATE = "player_state";
    public static final String REMAINING_LIVES = "remaining_lives";
    public static final String TIMER_REMAINING = "timer_remaining";
    public static final String COMMAND_RESULT = "command_result";
    public static final String SCRIPT_RESULT = "script_result";
    public static final String DEATH_CAUSE = "death_cause";
    public static final String DEATH_KILLER = "death_killer";
    public static final String DEATH_KILLER_TYPE = "death_killer_type";
    public static final String DEATH_KILLER_MOB_ID = "death_killer_mob_id";
    public static final String DEATH_KILLER_SOURCE = "death_killer_source";
    public static final String MOB_DEATH_ID = "mob_death_id";
    public static final String MOB_DEATH_SOURCE = "mob_death_source";
    public static final String MOB_DEATH_TYPE = "mob_death_type";
    public static final String MOB_DEATH_IS_BOSS = "mob_death_is_boss";
    public static final String DAMAGE_TAKEN_RECENT = "damage_taken_recent";
    public static final String PARTY_SIZE = "party_size";
    public static final String TIME_ELAPSED = "time_elapsed";
    public static final String MOBS_ALIVE = "mobs_alive";
    public static final String SCORE_DAMAGE = "score_damage";
    public static final String SCORE_KILLS = "score_kills";
    public static final String SCORE_HEAL = "score_heal";
    public static final String SCORE_DEATH = "score_death";
    public static final String SCORE_DEFENSE = "score_defense";
    public static final String SCORE_TOTAL = "score_total";
    public static final String KILL_COUNT_PREFIX = "kill_count:";

    public static String waveCleared(String spawnId) {
        return "wave_cleared:" + spawnId;
    }

    public static String bossKilled(String bossId) {
        return "boss_killed:" + bossId;
    }

    public static String killCount(String target) {
        return KILL_COUNT_PREFIX + target;
    }

    public static boolean killCountKeyMatches(String target, String key) {
        if (target == null || target.isBlank() || key == null || key.isBlank()) {
            return false;
        }
        if ((target.indexOf(':') >= 0) != (key.indexOf(':') >= 0)) {
            return false;
        }
        return FlowRuntime.matchesMob(target, key);
    }

    public static int killCount(Map<String, Object> facts, String target) {
        if (facts == null || target == null || target.isBlank()) {
            return 0;
        }
        int total = 0;
        for (Map.Entry<String, Object> entry : facts.entrySet()) {
            String key = entry.getKey();
            if (key == null || !key.startsWith(KILL_COUNT_PREFIX)) {
                continue;
            }
            if (!killCountKeyMatches(target, key.substring(KILL_COUNT_PREFIX.length()))) {
                continue;
            }
            Object value = entry.getValue();
            if (value instanceof Number number) {
                total += number.intValue();
            } else if (value != null) {
                try {
                    total += Integer.parseInt(String.valueOf(value));
                } catch (NumberFormatException ignored) {
                    total += 0;
                }
            }
        }
        return total;
    }

    public static String timerMark(String moduleId) {
        return "timer_mark:" + moduleId;
    }

    public static String cooldown(String key) {
        return "cooldown:" + key;
    }

    public static String killStreak(String moduleId, UUID playerId) {
        return "kill_streak:" + moduleId + ":" + playerId;
    }

    public static String killStreakReached(String moduleId) {
        return "kill_streak_reached:" + moduleId;
    }

    public static String lootChestOwner(String moduleId) {
        return "loot_chest_owner:" + moduleId;
    }

    public static String lootChestRefill(String moduleId) {
        return "loot_chest_refill:" + moduleId;
    }

    private Facts() {
    }
}
