package emaki.jiuwu.craft.corelib.api.expression;

import java.util.List;

public interface NumericEvaluationResult {

    boolean success();

    double value();

    List<String> issues();
}
