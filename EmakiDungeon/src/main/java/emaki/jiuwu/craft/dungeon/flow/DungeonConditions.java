package emaki.jiuwu.craft.dungeon.flow;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.corelib.api.condition.ConditionContext;
import emaki.jiuwu.craft.corelib.api.condition.CoreCondition;
import emaki.jiuwu.craft.corelib.api.condition.CoreConditionOutcome;
import emaki.jiuwu.craft.corelib.api.text.Texts;

public final class DungeonConditions {

    public static final String FACT_PREFIX = "dungeon.fact.";

    private DungeonConditions() {
    }

    public static @NotNull List<CoreCondition> all() {
        return List.of(
                new Range(),
                new Region(),
                new BlockInteract(),
                new BlockActivate(),
                new Redstone(),
                new Clear(),
                new BossKill(),
                new KillCount(),
                new Timer(),
                new Item(),
                new Command(),
                new PlayerState(),
                new Script(),
                new DeathCause(),
                new MobKilled(),
                new DamageTaken(),
                new HealthBelow(),
                new ScoreAbove(),
                new PartySize(),
                new TimeElapsed(),
                new ItemsHave(),
                new MobsAlive(),
                new PotionActive(),
                new CooldownReady(),
                new Variable()
        );
    }

    static int killCount(ConditionContext context, String target) {
        if (context == null || context.variables() == null || target == null || target.isBlank()) {
            return 0;
        }
        String prefix = FACT_PREFIX + Facts.KILL_COUNT_PREFIX;
        int total = 0;
        for (Map.Entry<String, Object> entry : context.variables().entrySet()) {
            String key = entry.getKey();
            if (key == null || !key.startsWith(prefix)) {
                continue;
            }
            if (!Facts.killCountKeyMatches(target, key.substring(prefix.length()))) {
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

    static Object fact(ConditionContext context, String key) {
        if (context == null || context.variables() == null) {
            return null;
        }
        return context.variables().get(FACT_PREFIX + key);
    }

    static boolean factFlag(ConditionContext context, String key) {
        return Boolean.TRUE.equals(fact(context, key));
    }

    static int factInt(ConditionContext context, String key, int fallback) {
        Object value = fact(context, key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return value == null ? fallback : Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    static double factDouble(ConditionContext context, String key, double fallback) {
        Object value = fact(context, key);
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return value == null ? fallback : Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    static long factLong(ConditionContext context, String key, long fallback) {
        Object value = fact(context, key);
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return value == null ? fallback : Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    static String field(Map<String, Object> fields, String key, String fallback) {
        Object value = fields == null ? null : fields.get(key);
        String text = Texts.toStringSafe(value).trim();
        return Texts.isBlank(text) ? fallback : text;
    }

    static int intField(Map<String, Object> fields, String key, int fallback) {
        Object value = fields == null ? null : fields.get(key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return value == null ? fallback : Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    static double doubleField(Map<String, Object> fields, String key, double fallback) {
        Object value = fields == null ? null : fields.get(key);
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return value == null ? fallback : Double.parseDouble(String.valueOf(value).trim());
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    static boolean flagField(Map<String, Object> fields, String key, boolean fallback) {
        Object value = fields == null ? null : fields.get(key);
        if (value instanceof Boolean flag) {
            return flag;
        }
        return value == null ? fallback : Boolean.parseBoolean(String.valueOf(value).trim());
    }

    static Player playerOf(ConditionContext context) {
        return context == null ? null : context.player();
    }

    static double maxHealth(Player player) {
        AttributeInstance attribute = player.getAttribute(Attribute.MAX_HEALTH);
        return attribute == null ? 20.0D : attribute.getValue();
    }

    static CoreConditionOutcome verdict(boolean passed) {
        return passed ? CoreConditionOutcome.PASS : CoreConditionOutcome.FAIL;
    }

    static String lower(Object value) {
        return Texts.toStringSafe(value).trim().toLowerCase(Locale.ROOT);
    }

    static final class Range implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "range";
        }

        @Override
        public @NotNull String description() {
            return "范围内玩家或生物数量达标";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            int required = intField(fields, "min_players", 1);
            boolean mob = "mob".equals(field(fields, "target", "player"));
            int actual = mob
                    ? factInt(context, Facts.RANGE_MOBS, 0)
                    : factInt(context, Facts.RANGE_PLAYERS, 0);
            return verdict(actual >= required);
        }
    }

    static final class Region implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "region";
        }

        @Override
        public @NotNull String description() {
            return "区域进入或离开";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            boolean leave = "leave".equals(field(fields, "direction", "enter"));
            return verdict(factFlag(context, leave ? Facts.REGION_LEFT : Facts.REGION_ENTERED));
        }
    }

    static final class BlockInteract implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "block_interact";
        }

        @Override
        public @NotNull String description() {
            return "方块点击方式匹配";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            String expected = field(fields, "click", "right");
            return verdict(expected.equalsIgnoreCase(Texts.toStringSafe(fact(context, Facts.CLICK))));
        }
    }

    static final class BlockActivate implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "block_activate";
        }

        @Override
        public @NotNull String description() {
            return "方块已被激活";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            return verdict(factFlag(context, Facts.BLOCK_ACTIVATE));
        }
    }

    static final class Redstone implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "redstone";
        }

        @Override
        public @NotNull String description() {
            return "红石等级匹配";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            String expected = field(fields, "level", "change");
            String actual = Texts.toStringSafe(fact(context, Facts.REDSTONE_LEVEL));
            if ("change".equals(expected)) {
                return verdict(!actual.isEmpty() && !"null".equals(actual));
            }
            return verdict(expected.equalsIgnoreCase(actual));
        }
    }

    static final class Clear implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "clear";
        }

        @Override
        public @NotNull String description() {
            return "指定刷怪点波次已清空";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            return verdict(factFlag(context, Facts.waveCleared(field(fields, "spawn", ""))));
        }
    }

    static final class BossKill implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "boss_kill";
        }

        @Override
        public @NotNull String description() {
            return "指定 Boss 已被击杀";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            return verdict(factFlag(context, Facts.bossKilled(field(fields, "boss_id", ""))));
        }
    }

    static final class KillCount implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "kill_count";
        }

        @Override
        public @NotNull String description() {
            return "击杀计数达标";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            int required = intField(fields, "count", 1);
            return verdict(killCount(context, field(fields, "target", "")) >= required);
        }
    }

    static final class Timer implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "timer";
        }

        @Override
        public @NotNull String description() {
            return "模块计时器已到点";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            return verdict(factFlag(context, Facts.timerMark(field(fields, "module", ""))));
        }
    }

    static final class Item implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "item";
        }

        @Override
        public @NotNull String description() {
            return "玩家交互了要求物品";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            return verdict(factFlag(context, Facts.ITEM_INTERACTED));
        }
    }

    static final class Command implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "command";
        }

        @Override
        public @NotNull String description() {
            return "命令返回结果匹配";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            String expected = field(fields, "expected", "true");
            return verdict(expected.equalsIgnoreCase(Texts.toStringSafe(fact(context, Facts.COMMAND_RESULT))));
        }
    }

    static final class PlayerState implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "player_state";
        }

        @Override
        public @NotNull String description() {
            return "玩家状态与剩余生命数匹配";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            int remainingRequired = intField(fields, "remaining_lives", -1);
            if (remainingRequired >= 0
                    && factInt(context, Facts.REMAINING_LIVES, Integer.MAX_VALUE) > remainingRequired) {
                return CoreConditionOutcome.FAIL;
            }
            String actual = Texts.toStringSafe(fact(context, Facts.PLAYER_STATE));
            if (actual.isEmpty() || "null".equals(actual)) {
                return CoreConditionOutcome.FAIL;
            }
            return verdict(field(fields, "state", "dead").equalsIgnoreCase(actual));
        }
    }

    static final class DeathCause implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "death_cause";
        }

        @Override
        public @NotNull String description() {
            return "玩家死因命中列表";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            String actual = Texts.toStringSafe(fact(context, Facts.DEATH_CAUSE));
            if (actual.isEmpty() || "null".equals(actual)) {
                return CoreConditionOutcome.FAIL;
            }
            List<String> causes = textList(fields, "causes");
            if (causes.isEmpty()) {
                return CoreConditionOutcome.FAIL;
            }
            for (String cause : causes) {
                if (cause.equalsIgnoreCase(actual)) {
                    return CoreConditionOutcome.PASS;
                }
            }
            return CoreConditionOutcome.FAIL;
        }
    }

    static final class MobKilled implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "mob_killed";
        }

        @Override
        public @NotNull String description() {
            return "最近一次生物死亡命中 mobId 与来源列表";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            String actualId = Texts.toStringSafe(fact(context, Facts.MOB_DEATH_ID));
            String actualSource = Texts.toStringSafe(fact(context, Facts.MOB_DEATH_SOURCE));
            if (actualId.isEmpty() || "null".equals(actualId)) {
                return CoreConditionOutcome.FAIL;
            }
            List<String> mobIds = textList(fields, "mob_ids");
            List<String> sources = textList(fields, "sources");
            if (mobIds.isEmpty() && sources.isEmpty()) {
                return CoreConditionOutcome.FAIL;
            }
            if (!mobIds.isEmpty() && !containsIgnoreCase(mobIds, actualId)) {
                return CoreConditionOutcome.FAIL;
            }
            if (!sources.isEmpty() && !containsIgnoreCase(sources, actualSource)) {
                return CoreConditionOutcome.FAIL;
            }
            return CoreConditionOutcome.PASS;
        }
    }

    static List<String> textList(Map<String, Object> fields, String key) {
        Object value = fields == null ? null : fields.get(key);
        List<String> parsed = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object entry : list) {
                String text = Texts.toStringSafe(entry).trim();
                if (!text.isEmpty()) {
                    parsed.add(text);
                }
            }
            return parsed;
        }
        String text = Texts.toStringSafe(value).trim();
        if (!text.isEmpty()) {
            for (String part : text.split(",")) {
                String trimmed = part.trim();
                if (!trimmed.isEmpty()) {
                    parsed.add(trimmed);
                }
            }
        }
        return parsed;
    }

    static boolean containsIgnoreCase(List<String> values, String actual) {
        for (String value : values) {
            if (value.equalsIgnoreCase(actual)) {
                return true;
            }
        }
        return false;
    }

    static final class Script implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "script";
        }

        @Override
        public @NotNull String description() {
            return "脚本阶段结果未被拒绝";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            Object result = fact(context, Facts.SCRIPT_RESULT);
            return verdict(result == null || Boolean.TRUE.equals(result));
        }
    }

    static final class DamageTaken implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "damage_taken";
        }

        @Override
        public @NotNull String description() {
            return "玩家最近一次或累计受到的伤害达到阈值";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            double required = doubleField(fields, "amount", 0.0D);
            boolean total = flagField(fields, "total", false);
            double actual = total
                    ? factDouble(context, Facts.SCORE_DEFENSE, 0.0D)
                    : factDouble(context, Facts.DAMAGE_TAKEN_RECENT, 0.0D);
            return verdict(actual >= required);
        }
    }

    static final class HealthBelow implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "health_below";
        }

        @Override
        public @NotNull String description() {
            return "玩家当前生命比例低于阈值";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            Player player = playerOf(context);
            if (player == null) {
                return CoreConditionOutcome.FAIL;
            }
            double max = maxHealth(player);
            if (max <= 0.0D) {
                return CoreConditionOutcome.FAIL;
            }
            double required = doubleField(fields, "percent", 30.0D);
            double percent = player.getHealth() / max * 100.0D;
            return verdict(percent < required);
        }
    }

    static final class ScoreAbove implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "score_above";
        }

        @Override
        public @NotNull String description() {
            return "玩家单项分数或五项总分高于阈值";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            double required = doubleField(fields, "amount", 0.0D);
            String stat = lower(field(fields, "stat", "total"));
            String key = switch (stat) {
                case "damage" -> Facts.SCORE_DAMAGE;
                case "kills" -> Facts.SCORE_KILLS;
                case "heal" -> Facts.SCORE_HEAL;
                case "death" -> Facts.SCORE_DEATH;
                case "defense" -> Facts.SCORE_DEFENSE;
                default -> Facts.SCORE_TOTAL;
            };
            return verdict(factDouble(context, key, 0.0D) > required);
        }
    }

    static final class PartySize implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "party_size";
        }

        @Override
        public @NotNull String description() {
            return "副本内玩家数落在区间内";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            int actual = factInt(context, Facts.PARTY_SIZE, 0);
            int minimum = intField(fields, "min", 1);
            int maximum = intField(fields, "max", -1);
            if (actual < minimum) {
                return CoreConditionOutcome.FAIL;
            }
            return verdict(maximum < 0 || actual <= maximum);
        }
    }

    static final class TimeElapsed implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "time_elapsed";
        }

        @Override
        public @NotNull String description() {
            return "副本已进行秒数达到阈值";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            int required = intField(fields, "seconds", 0);
            return verdict(factInt(context, Facts.TIME_ELAPSED, 0) >= required);
        }
    }

    static final class ItemsHave implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "items_have";
        }

        @Override
        public @NotNull String description() {
            return "玩家背包内指定物品数量达到阈值";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            Player player = playerOf(context);
            String item = field(fields, "item", "");
            if (player == null || item.isEmpty()) {
                return CoreConditionOutcome.FAIL;
            }
            int required = intField(fields, "amount", 1);
            int actual = 0;
            for (ItemStack stack : player.getInventory().getContents()) {
                if (stack == null || stack.getAmount() <= 0) {
                    continue;
                }
                if (item.equalsIgnoreCase(MobIdentity.dropId(stack))) {
                    actual += stack.getAmount();
                }
            }
            return verdict(actual >= required);
        }
    }

    static final class MobsAlive implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "mobs_alive";
        }

        @Override
        public @NotNull String description() {
            return "副本内存活生物数满足比较方式";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            int required = intField(fields, "count", 0);
            int actual = factInt(context, Facts.MOBS_ALIVE, 0);
            String mode = lower(field(fields, "mode", "at_least"));
            return verdict(switch (mode) {
                case "at_most" -> actual <= required;
                case "exactly" -> actual == required;
                default -> actual >= required;
            });
        }
    }

    static final class PotionActive implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "potion_active";
        }

        @Override
        public @NotNull String description() {
            return "玩家身上存在指定药水效果";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            Player player = playerOf(context);
            String effect = field(fields, "effect", "");
            if (player == null || effect.isEmpty()) {
                return CoreConditionOutcome.FAIL;
            }
            NamespacedKey key = NamespacedKey.fromString(effect.toLowerCase(Locale.ROOT));
            PotionEffectType type = key == null ? null : Registry.MOB_EFFECT.get(key);
            if (type == null) {
                return CoreConditionOutcome.FAIL;
            }
            PotionEffect active = player.getPotionEffect(type);
            if (active == null) {
                return CoreConditionOutcome.FAIL;
            }
            int required = intField(fields, "amplifier", -1);
            return verdict(required < 0 || active.getAmplifier() >= required);
        }
    }

    static final class CooldownReady implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "cooldown_ready";
        }

        @Override
        public @NotNull String description() {
            return "指定冷却不存在或已到期";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            String key = field(fields, "key", "");
            Object deadline = fact(context, Facts.cooldown(key));
            if (deadline == null) {
                return CoreConditionOutcome.PASS;
            }
            long until = factLong(context, Facts.cooldown(key), 0L);
            return verdict(System.currentTimeMillis() >= until);
        }
    }

    static final class Variable implements CoreCondition {

        @Override
        public @NotNull String id() {
            return "variable";
        }

        @Override
        public @NotNull String description() {
            return "实例变量与期望值匹配";
        }

        @Override
        public @NotNull CoreConditionOutcome test(@NotNull Map<String, Object> fields, @NotNull ConditionContext context) {
            String key = field(fields, "key", "");
            if (key.isEmpty()) {
                return CoreConditionOutcome.FAIL;
            }
            Object actual = fact(context, key);
            if (actual == null) {
                return CoreConditionOutcome.FAIL;
            }
            String expected = field(fields, "value", "");
            String mode = lower(field(fields, "mode", "equals"));
            if ("equals".equals(mode)) {
                return verdict(Texts.toStringSafe(actual).trim().equalsIgnoreCase(expected));
            }
            double left = parseDouble(actual);
            double right = parseDouble(expected);
            if (Double.isNaN(left) || Double.isNaN(right)) {
                return CoreConditionOutcome.FAIL;
            }
            return verdict(switch (mode) {
                case "at_most" -> left <= right;
                case "exactly" -> left == right;
                default -> left >= right;
            });
        }

        private static double parseDouble(Object value) {
            if (value instanceof Number number) {
                return number.doubleValue();
            }
            try {
                return Double.parseDouble(String.valueOf(value).trim());
            } catch (NumberFormatException exception) {
                return Double.NaN;
            }
        }
    }
}
