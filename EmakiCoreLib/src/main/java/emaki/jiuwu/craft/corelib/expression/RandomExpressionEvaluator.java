package emaki.jiuwu.craft.corelib.expression;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import emaki.jiuwu.craft.corelib.api.config.ConfigNodes;
import emaki.jiuwu.craft.corelib.expression.ExpressionEngine.NumericEvaluationResult;
import emaki.jiuwu.craft.corelib.api.math.Numbers;
import emaki.jiuwu.craft.corelib.api.math.Randoms;
import emaki.jiuwu.craft.corelib.api.text.Texts;

final class RandomExpressionEvaluator {

    static final Pattern RANGE_PATTERN = Pattern.compile("^\\s*(.+)\\s*~\\s*(.+)\\s*$");
    private static final int DEFAULT_RANDOM_MAX_ATTEMPTS = 128;
    private static final int MAX_DECIMAL_PLACES = 10;

    private RandomExpressionEvaluator() {
    }

    static NumericEvaluationResult evaluateRandomConfigDetailed(Object config,
            ExpressionEngine.NumericEvaluationScope scope,
            int depth,
            int maxNestedDepth) {
        if (depth > maxNestedDepth) {
            return NumericEvaluationResult.failure("数值配置超过最大嵌套深度 "
                    + maxNestedDepth + ".");
        }
        if (config == null) {
            return NumericEvaluationResult.failure("数值配置缺失.");
        }
        if (config instanceof Number number) {
            return NumericEvaluationResult.success(number.doubleValue());
        }
        if (config instanceof Boolean) {
            return NumericEvaluationResult.failure("布尔值不能用作数值配置.");
        }
        if (config instanceof String text) {
            return evaluateNumericTextDetailed(text, scope, depth + 1, maxNestedDepth);
        }

        ExpressionEngine.NumericEvaluationScope scoped = ExpressionEngine.scopeWithConfigVariables(config, scope);
        String type = ExpressionEngine.normalizedConfigType(config);
        NumericEvaluationResult result;
        if (Texts.isBlank(type)) {
            Object value = ConfigNodes.get(config, "value");
            if (value != null) {
                result = evaluateRandomConfigDetailed(value, scoped, depth + 1, maxNestedDepth);
            } else if (ConfigNodes.get(config, "min") != null && ConfigNodes.get(config, "max") != null) {
                result = evaluateUniformDetailed(config, scoped, depth + 1, maxNestedDepth);
            } else {
                return NumericEvaluationResult.failure("数值配置未声明受支持的类型或数值字段.");
            }
        } else {
            result = switch (type) {
                case "constant" ->
                    evaluateRequiredChildConfig(config, "value", scoped, depth + 1, "constant", maxNestedDepth);
                case "range" ->
                    evaluateRangeDetailed(config, scoped, depth + 1, maxNestedDepth);
                case "uniform" ->
                    evaluateUniformDetailed(config, scoped, depth + 1, maxNestedDepth);
                case "gaussian" ->
                    evaluateGaussianDetailed(config, scoped, depth + 1, maxNestedDepth);
                case "skew_normal" ->
                    evaluateSkewNormalDetailed(config, scoped, depth + 1, maxNestedDepth);
                case "triangle" ->
                    evaluateTriangleDetailed(config, scoped, depth + 1, maxNestedDepth);
                case "expression" ->
                    evaluateRequiredChildConfig(config, "value", scoped, depth + 1, "expression", maxNestedDepth);
                case "string", "boolean", "papi" ->
                    NumericEvaluationResult.failure("配置类型 '" + type
                            + "' 不能用于需要数值配置之处.");
                default ->
                    NumericEvaluationResult.failure("不支持的数值配置类型 '" + type
                            + "'.支持的类型: constant, range, uniform, gaussian, skew_normal, triangle, expression.");
            };
        }
        if (!result.success()) {
            return result;
        }
        return applyOutputType(config, result, scoped, depth, maxNestedDepth);
    }

    private static NumericEvaluationResult applyOutputType(Object config,
            NumericEvaluationResult result,
            ExpressionEngine.NumericEvaluationScope scope,
            int depth,
            int maxNestedDepth) {
        Object rawOutputType = ConfigNodes.get(config, "output_type");
        Object rawDecimalPlaces = ConfigNodes.get(config, "decimal_places");
        if (rawOutputType == null && rawDecimalPlaces == null) {
            return result;
        }
        String outputType = rawOutputType == null
                ? "double"
                : Texts.lower(Texts.toStringSafe(rawOutputType)).trim();
        if (!"int".equals(outputType) && !"double".equals(outputType)) {
            return NumericEvaluationResult.failure("不支持的随机数输出类型 '" + outputType
                    + "'.支持的类型: int, double.");
        }
        if (!Double.isFinite(result.value())) {
            return NumericEvaluationResult.failure("随机数结果不是有限值, 无法转换输出类型.");
        }
        if (rawDecimalPlaces == null) {
            if ("int".equals(outputType)) {
                BigDecimal rounded = BigDecimal.valueOf(result.value()).setScale(0, RoundingMode.HALF_UP);
                return NumericEvaluationResult.success(rounded.doubleValue(), rounded.toPlainString());
            }
            return NumericEvaluationResult.success(result.value());
        }
        if ("int".equals(outputType)) {
            return NumericEvaluationResult.failure("随机数输出类型为 'int' 时不能设置 'decimal_places'.");
        }
        NumericEvaluationResult decimalPlacesResult = evaluateRandomConfigDetailed(
                rawDecimalPlaces, scope, depth + 1, maxNestedDepth);
        if (!decimalPlacesResult.success()) {
            List<String> issues = new ArrayList<>();
            issues.add("随机数配置的 'decimal_places' 无效.");
            issues.addAll(decimalPlacesResult.issues());
            return NumericEvaluationResult.failure(issues);
        }
        double decimalPlacesValue = decimalPlacesResult.value();
        if (decimalPlacesValue != Math.rint(decimalPlacesValue)
                || decimalPlacesValue < 0D
                || decimalPlacesValue > MAX_DECIMAL_PLACES) {
            return NumericEvaluationResult.failure("随机数配置的 'decimal_places' 必须是 0 到 "
                    + MAX_DECIMAL_PLACES + " 之间的整数.");
        }
        int decimalPlaces = (int) decimalPlacesValue;
        BigDecimal rounded = BigDecimal.valueOf(result.value()).setScale(decimalPlaces, RoundingMode.HALF_UP);
        return NumericEvaluationResult.success(rounded.doubleValue(), rounded.toPlainString());
    }

    static NumericEvaluationResult evaluateNumericTextDetailed(String text,
            ExpressionEngine.NumericEvaluationScope scope,
            int depth,
            int maxNestedDepth) {
        String prepared = Texts.trim(text);
        if (Texts.isBlank(prepared)) {
            return NumericEvaluationResult.failure("数值文本为空.");
        }
        Matcher matcher = RANGE_PATTERN.matcher(prepared);
        if (matcher.matches()) {
            NumericEvaluationResult min = ExpressionEngine.evaluateNumberDetailed(matcher.group(1), scope, depth + 1);
            NumericEvaluationResult max = ExpressionEngine.evaluateNumberDetailed(matcher.group(2), scope, depth + 1);
            List<String> issues = new ArrayList<>();
            issues.addAll(min.issues());
            issues.addAll(max.issues());
            if (!min.success() || !max.success()) {
                return NumericEvaluationResult.failure(issues);
            }
            return NumericEvaluationResult.success(Randoms.uniform(min.value(), max.value()));
        }
        if (Numbers.isNumeric(prepared)) {
            return NumericEvaluationResult.success(Numbers.tryParseDouble(prepared, 0D));
        }
        if (ExpressionEngine.parseBooleanLiteral(prepared) != null) {
            return NumericEvaluationResult.failure("布尔文本不能用作数值文本: "
                    + ExpressionEngine.abbreviate(prepared));
        }
        return ExpressionEngine.evaluateNumberDetailed(prepared, scope, depth + 1);
    }

    private static NumericEvaluationResult evaluateRangeDetailed(Object config,
            ExpressionEngine.NumericEvaluationScope scope,
            int depth,
            int maxNestedDepth) {
        Object value = ConfigNodes.get(config, "value");
        if (value != null) {
            return evaluateRandomConfigDetailed(value, scope, depth + 1, maxNestedDepth);
        }
        return evaluateUniformDetailed(config, scope, depth + 1, maxNestedDepth);
    }

    private static NumericEvaluationResult evaluateUniformDetailed(Object config,
            ExpressionEngine.NumericEvaluationScope scope,
            int depth,
            int maxNestedDepth) {
        NumericEvaluationResult min = evaluateRequiredChildConfig(config, "min", scope, depth + 1, "uniform", maxNestedDepth);
        NumericEvaluationResult max = evaluateRequiredChildConfig(config, "max", scope, depth + 1, "uniform", maxNestedDepth);
        List<String> issues = new ArrayList<>();
        issues.addAll(min.issues());
        issues.addAll(max.issues());
        if (!min.success() || !max.success()) {
            return NumericEvaluationResult.failure(issues);
        }
        return NumericEvaluationResult.success(Randoms.uniform(min.value(), max.value()));
    }

    private static NumericEvaluationResult evaluateGaussianDetailed(Object config,
            ExpressionEngine.NumericEvaluationScope scope,
            int depth,
            int maxNestedDepth) {
        DistributionParamsResult paramsResult = resolveDistributionParamsDetailed(config, scope, depth + 1, maxNestedDepth);
        if (!paramsResult.issues().isEmpty()) {
            return NumericEvaluationResult.failure(paramsResult.issues());
        }
        DistributionParams params = paramsResult.params();
        return NumericEvaluationResult.success(Randoms.gaussian(
                params.mean(),
                params.stdDev(),
                params.min(),
                params.max(),
                params.maxAttempts()
        ));
    }

    private static NumericEvaluationResult evaluateSkewNormalDetailed(Object config,
            ExpressionEngine.NumericEvaluationScope scope,
            int depth,
            int maxNestedDepth) {
        DistributionParamsResult paramsResult = resolveDistributionParamsDetailed(config, scope, depth + 1, maxNestedDepth);
        OptionalNumericResult skewness = optionalNumberDetailed(ConfigNodes.get(config, "skewness"), scope, depth + 1, maxNestedDepth);
        List<String> issues = new ArrayList<>();
        issues.addAll(paramsResult.issues());
        issues.addAll(skewness.issues());
        if (!issues.isEmpty()) {
            return NumericEvaluationResult.failure(issues);
        }
        DistributionParams params = paramsResult.params();
        return NumericEvaluationResult.success(Randoms.skewNormal(
                params.mean(),
                params.stdDev(),
                skewness.value() == null ? 0D : skewness.value(),
                params.min(),
                params.max(),
                params.maxAttempts()
        ));
    }

    private static NumericEvaluationResult evaluateTriangleDetailed(Object config,
            ExpressionEngine.NumericEvaluationScope scope,
            int depth,
            int maxNestedDepth) {
        OptionalNumericResult mode = optionalNumberDetailed(ConfigNodes.get(config, "mode"), scope, depth + 1, maxNestedDepth);
        OptionalNumericResult deviation = optionalNumberDetailed(ConfigNodes.get(config, "deviation"), scope, depth + 1, maxNestedDepth);
        List<String> issues = new ArrayList<>();
        issues.addAll(mode.issues());
        issues.addAll(deviation.issues());
        if (!issues.isEmpty()) {
            return NumericEvaluationResult.failure(issues);
        }
        return NumericEvaluationResult.success(Randoms.triangle(
                mode.value() == null ? 0D : mode.value(),
                deviation.value() == null ? 1D : deviation.value()
        ));
    }

    static NumericEvaluationResult evaluateRequiredChildConfig(Object config,
            String key,
            ExpressionEngine.NumericEvaluationScope scope,
            int depth,
            String type,
            int maxNestedDepth) {
        Object value = ConfigNodes.get(config, key);
        if (value == null) {
            return NumericEvaluationResult.failure("数值配置类型 '" + type
                    + "' 缺少必需字段 '" + key + "'.");
        }
        NumericEvaluationResult result = evaluateRandomConfigDetailed(value, scope, depth + 1, maxNestedDepth);
        if (result.success()) {
            return result;
        }
        List<String> issues = new ArrayList<>();
        issues.add("数值配置字段 '" + key + "'(类型 '" + type + "') 无效.");
        issues.addAll(result.issues());
        return NumericEvaluationResult.failure(issues);
    }

    static OptionalNumericResult optionalNumberDetailed(Object value,
            ExpressionEngine.NumericEvaluationScope scope,
            int depth,
            int maxNestedDepth) {
        if (value == null) {
            return new OptionalNumericResult(null, List.of());
        }
        NumericEvaluationResult result = evaluateRandomConfigDetailed(value, scope, depth + 1, maxNestedDepth);
        return result.success()
                ? new OptionalNumericResult(result.value(), List.of())
                : new OptionalNumericResult(null, result.issues());
    }

    private static DistributionParamsResult resolveDistributionParamsDetailed(Object config,
            ExpressionEngine.NumericEvaluationScope scope,
            int depth,
            int maxNestedDepth) {
        OptionalNumericResult min = optionalNumberDetailed(ConfigNodes.get(config, "min"), scope, depth + 1, maxNestedDepth);
        OptionalNumericResult max = optionalNumberDetailed(ConfigNodes.get(config, "max"), scope, depth + 1, maxNestedDepth);
        OptionalNumericResult mean = optionalNumberDetailed(ConfigNodes.get(config, "mean"), scope, depth + 1, maxNestedDepth);
        Object stdDevValue = ConfigNodes.get(config, "std_dev");
        if (stdDevValue == null) {
            stdDevValue = ConfigNodes.get(config, "std-dev");
        }
        OptionalNumericResult stdDev = optionalNumberDetailed(stdDevValue, scope, depth + 1, maxNestedDepth);
        OptionalNumericResult maxAttempts = optionalNumberDetailed(ConfigNodes.get(config, "max_attempts"),
                scope, depth + 1, maxNestedDepth);
        List<String> issues = new ArrayList<>();
        issues.addAll(min.issues());
        issues.addAll(max.issues());
        issues.addAll(mean.issues());
        issues.addAll(stdDev.issues());
        issues.addAll(maxAttempts.issues());
        if (!issues.isEmpty()) {
            return new DistributionParamsResult(null, issues);
        }
        double effectiveMean = mean.value() == null
                ? min.value() != null && max.value() != null ? (min.value() + max.value()) / 2D : 0D
                : mean.value();
        double effectiveStdDev = stdDev.value() == null
                ? min.value() != null && max.value() != null ? Math.abs(max.value() - min.value()) / 6D : 1D
                : stdDev.value();
        int effectiveMaxAttempts = maxAttempts.value() == null
                ? DEFAULT_RANDOM_MAX_ATTEMPTS
                : Math.max(1, (int) Math.round(maxAttempts.value()));
        return new DistributionParamsResult(new DistributionParams(
                min.value(),
                max.value(),
                effectiveMean,
                effectiveStdDev,
                effectiveMaxAttempts
        ), List.of());
    }

    record DistributionParams(Double min, Double max, double mean, double stdDev, int maxAttempts) {

    }

    record DistributionParamsResult(DistributionParams params, List<String> issues) {

        DistributionParamsResult {
            issues = issues == null || issues.isEmpty() ? List.of() : List.copyOf(issues);
        }
    }

    record OptionalNumericResult(Double value, List<String> issues) {

        OptionalNumericResult {
            issues = issues == null || issues.isEmpty() ? List.of() : List.copyOf(issues);
        }
    }
}
