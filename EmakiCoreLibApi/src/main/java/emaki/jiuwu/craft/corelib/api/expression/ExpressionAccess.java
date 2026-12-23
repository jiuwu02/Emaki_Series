package emaki.jiuwu.craft.corelib.api.expression;

import java.util.List;
import java.util.Map;
import org.bukkit.entity.Player;

/** Backend port for expression evaluation used by the API facade. */
public interface ExpressionAccess {

    double evaluate(String expression);

    double evaluate(String expression, Map<String, ?> variables);

    NumericEvaluationResult evaluateNumericDetailed(String expression);

    NumericEvaluationResult evaluateNumericDetailed(String expression, Map<String, ?> variables);

    String evaluateStringConfig(Object config);

    String evaluateStringConfig(Object config, Map<String, ?> variables);

    String evaluateStringConfig(Object config, Map<String, ?> variables, Player player);

    Boolean evaluateBoolean(String expression);

    Boolean evaluateBoolean(String expression, Map<String, ?> variables);

    boolean evaluateBoolean(String expression, Map<String, ?> variables, boolean fallback);

    List<String> evaluateStringLinesConfig(Object config);

    List<String> evaluateStringLinesConfig(Object config, Map<String, ?> variables);

    List<String> evaluateStringLinesConfig(Object config, Map<String, ?> variables, Player player);

    double evaluateRandomConfig(Object config);

    double evaluateRandomConfig(Object config, Map<String, ?> variables);

    Map<String, Object> resolveMixedVariables(Map<String, Object> rawValues, Map<String, ?> context);

    Map<String, Object> resolveMixedVariables(Map<String, Object> rawValues, Map<String, ?> context, Player player);

    boolean containsPapi(Object raw);

    void clearThreadLocalCache();
}
