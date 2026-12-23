package emaki.jiuwu.craft.corelib.expression;

import java.util.List;
import java.util.Map;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.expression.ExpressionAccess;
import emaki.jiuwu.craft.corelib.api.expression.NumericEvaluationResult;

public final class CoreExpressionAccess implements ExpressionAccess {

    @Override public double evaluate(String expression) { return ExpressionEngine.evaluate(expression); }

    @Override public double evaluate(String expression, Map<String, ?> variables) { return ExpressionEngine.evaluate(expression, variables); }

    @Override public NumericEvaluationResult evaluateNumericDetailed(String expression) { return ExpressionEngine.evaluateNumericDetailed(expression); }

    @Override public NumericEvaluationResult evaluateNumericDetailed(String expression, Map<String, ?> variables) { return ExpressionEngine.evaluateNumericDetailed(expression, variables); }

    @Override public String evaluateStringConfig(Object config) { return ExpressionEngine.evaluateStringConfig(config); }

    @Override public String evaluateStringConfig(Object config, Map<String, ?> variables) { return ExpressionEngine.evaluateStringConfig(config, variables); }

    @Override public String evaluateStringConfig(Object config, Map<String, ?> variables, Player player) { return ExpressionEngine.evaluateStringConfig(config, variables, player); }

    @Override public Boolean evaluateBoolean(String expression) { return ExpressionEngine.evaluateBoolean(expression); }

    @Override public Boolean evaluateBoolean(String expression, Map<String, ?> variables) { return ExpressionEngine.evaluateBoolean(expression, variables); }

    @Override public boolean evaluateBoolean(String expression, Map<String, ?> variables, boolean fallback) { return ExpressionEngine.evaluateBoolean(expression, variables, fallback); }

    @Override public List<String> evaluateStringLinesConfig(Object config) { return ExpressionEngine.evaluateStringLinesConfig(config); }

    @Override public List<String> evaluateStringLinesConfig(Object config, Map<String, ?> variables) { return ExpressionEngine.evaluateStringLinesConfig(config, variables); }

    @Override public List<String> evaluateStringLinesConfig(Object config, Map<String, ?> variables, Player player) { return ExpressionEngine.evaluateStringLinesConfig(config, variables, player); }

    @Override public double evaluateRandomConfig(Object config) { return ExpressionEngine.evaluateRandomConfig(config); }

    @Override public double evaluateRandomConfig(Object config, Map<String, ?> variables) { return ExpressionEngine.evaluateRandomConfig(config, variables); }

    @Override public Map<String, Object> resolveMixedVariables(Map<String, Object> rawValues, Map<String, ?> context) { return ExpressionEngine.resolveMixedVariables(rawValues, context); }

    @Override public Map<String, Object> resolveMixedVariables(Map<String, Object> rawValues, Map<String, ?> context, Player player) { return ExpressionEngine.resolveMixedVariables(rawValues, context, player); }

    @Override public boolean containsPapi(Object raw) { return ExpressionEngine.containsPapi(raw); }

    @Override public void clearThreadLocalCache() { ExpressionEngine.clearThreadLocalCache(); }
}
