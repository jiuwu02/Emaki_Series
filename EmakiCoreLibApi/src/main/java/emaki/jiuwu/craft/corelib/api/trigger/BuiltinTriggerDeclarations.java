package emaki.jiuwu.craft.corelib.api.trigger;

import java.util.List;
import java.util.Set;

import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.corelib.api.action.CoreActionTrigger;
import emaki.jiuwu.craft.corelib.api.action.pipeline.compile.PhaseContract;
import emaki.jiuwu.craft.corelib.api.action.pipeline.compile.TriggerContract;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerKind;

public final class BuiltinTriggerDeclarations {

    private static final String PHASE_ID = "default";

    private BuiltinTriggerDeclarations() {
    }

    public static @NotNull CoreActionTrigger of(@NotNull CoreTriggerKind kind) {
        return new CoreActionTrigger() {

            @Override
            public @NotNull String id() {
                return kind.namespacedId();
            }

            @Override
            public @NotNull TriggerContract contract() {
                return TriggerContract.declared(kind.namespacedId(), List.of(phase(kind)));
            }

            @Override
            public @NotNull String description() {
                return kind.displayNameKey();
            }
        };
    }

    public static @NotNull PhaseContract phase(@NotNull CoreTriggerKind kind) {
        return PhaseContract.declared(PHASE_ID, Set.of(), kind.providedVariables(), false);
    }
}