package emaki.jiuwu.craft.dungeon.flow;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.condition.ConditionContext;

public final class ConditionEvaluator {

    public interface LiveState {

        void contribute(UUID playerId, Map<String, Object> variables);
    }

    public record EvalContext(UUID playerId, Map<String, Object> facts) {

        public static EvalContext of(Map<String, Object> facts) {
            return new EvalContext(null, facts == null ? Map.of() : facts);
        }

        public Object fact(String key) {
            return facts == null ? null : facts.get(key);
        }

        public boolean factFlag(String key) {
            return Boolean.TRUE.equals(fact(key));
        }

        public int factInt(String key, int fallback) {
            Object value = fact(key);
            if (value instanceof Number number) {
                return number.intValue();
            }
            try {
                return value == null ? fallback : Integer.parseInt(String.valueOf(value));
            } catch (NumberFormatException exception) {
                return fallback;
            }
        }
    }

    private volatile LiveState live;

    public void bindLive(LiveState live) {
        this.live = live;
    }

    public boolean evaluate(ConditionDef condition, EvalContext context) {
        if (condition == null) {
            return true;
        }
        return evaluateAll(List.of(condition), "AND", context);
    }

    public boolean evaluateAll(List<ConditionDef> conditions, String logic, EvalContext context) {
        if (conditions == null || conditions.isEmpty()) {
            return true;
        }
        return emaki.jiuwu.craft.corelib.api.condition.ConditionEvaluator.evaluate(
                ConditionDef.asGroup(conditions, logic),
                null,
                true,
                toConditionContext(context)
        );
    }

    ConditionContext toConditionContext(EvalContext context) {
        Map<String, Object> variables = new LinkedHashMap<>();
        if (context != null && context.facts() != null) {
            for (Map.Entry<String, Object> entry : context.facts().entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    variables.put(DungeonConditions.FACT_PREFIX + entry.getKey(), entry.getValue());
                }
            }
        }
        UUID playerId = context == null ? null : context.playerId();
        Player player = playerId == null ? null : Bukkit.getPlayer(playerId);
        LiveState state = live;
        if (state != null) {
            state.contribute(playerId, variables);
        }
        if (variables.isEmpty() && player == null) {
            return ConditionContext.EMPTY;
        }
        return ConditionContext.of(player, null, variables);
    }
}
