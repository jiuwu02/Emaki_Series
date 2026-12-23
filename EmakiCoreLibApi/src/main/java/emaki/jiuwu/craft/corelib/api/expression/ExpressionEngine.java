package emaki.jiuwu.craft.corelib.api.expression;

import java.util.List;
import java.util.Map;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;

/** API facade for expression evaluation (delegates to the installed CoreLib bridge). */
public final class ExpressionEngine {

    private ExpressionEngine() {
    }

    public static void clearThreadLocalCache() {
        access().clearThreadLocalCache();
    }

    public static double evaluate(String expression) {
        return access().evaluate(expression);
    }

    public static double evaluate(String expression, Map<String, ?> variables) {
        return access().evaluate(expression, variables);
    }

    public static NumericEvaluationResult evaluateNumericDetailed(String expression) {
        return access().evaluateNumericDetailed(expression);
    }

    public static NumericEvaluationResult evaluateNumericDetailed(String expression, Map<String, ?> variables) {
        return access().evaluateNumericDetailed(expression, variables);
    }

    public static String evaluateStringConfig(Object config) {
        return access().evaluateStringConfig(config);
    }

    public static String evaluateStringConfig(Object config, Map<String, ?> variables) {
        return access().evaluateStringConfig(config, variables);
    }

    public static String evaluateStringConfig(Object config, Map<String, ?> variables, Player player) {
        return access().evaluateStringConfig(config, variables, player);
    }

    public static Boolean evaluateBoolean(String expression) {
        return access().evaluateBoolean(expression);
    }

    public static Boolean evaluateBoolean(String expression, Map<String, ?> variables) {
        return access().evaluateBoolean(expression, variables);
    }

    public static boolean evaluateBoolean(String expression, Map<String, ?> variables, boolean fallback) {
        return access().evaluateBoolean(expression, variables, fallback);
    }

    public static List<String> evaluateStringLinesConfig(Object config) {
        return access().evaluateStringLinesConfig(config);
    }

    public static List<String> evaluateStringLinesConfig(Object config, Map<String, ?> variables) {
        return access().evaluateStringLinesConfig(config, variables);
    }

    public static List<String> evaluateStringLinesConfig(Object config, Map<String, ?> variables, Player player) {
        return access().evaluateStringLinesConfig(config, variables, player);
    }

    public static double evaluateRandomConfig(Object config) {
        return access().evaluateRandomConfig(config);
    }

    public static double evaluateRandomConfig(Object config, Map<String, ?> variables) {
        return access().evaluateRandomConfig(config, variables);
    }

    public static Map<String, Object> resolveMixedVariables(Map<String, Object> rawValues, Map<String, ?> context) {
        return access().resolveMixedVariables(rawValues, context);
    }

    public static Map<String, Object> resolveMixedVariables(Map<String, Object> rawValues, Map<String, ?> context, Player player) {
        return access().resolveMixedVariables(rawValues, context, player);
    }

    public static boolean containsPapi(Object raw) {
        return access().containsPapi(raw);
    }

    private static ExpressionAccess access() {
        return EmakiCoreLibApi.expressionAccess();
    }
}
