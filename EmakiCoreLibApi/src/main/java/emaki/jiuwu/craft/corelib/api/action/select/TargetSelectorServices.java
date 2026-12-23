package emaki.jiuwu.craft.corelib.api.action.select;
import emaki.jiuwu.craft.corelib.api.action.select.TargetConditionEvaluator;
import emaki.jiuwu.craft.corelib.api.action.select.ConfiguredSelectorRepository;
import emaki.jiuwu.craft.corelib.api.action.select.TargetFactsReader;

import org.jetbrains.annotations.NotNull;

public record TargetSelectorServices(@NotNull ConfiguredSelectorRepository selectors,
        @NotNull TargetFactsReader factsReader,
        @NotNull TargetConditionEvaluator evaluator) {
}
