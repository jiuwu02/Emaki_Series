package emaki.jiuwu.craft.skills.trigger;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerCategory;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerKind;

/**
 * Read-only view over the built-in trigger surface, backed by CoreLib
 *
 * <p>Display names, categories and the enabled flag come from CoreLib: the names from its language
 * file, the categories from {@link CoreTriggerKind}, and the enabled flag from its {@code triggers}
 * configuration section. Skills keeps no trigger registry of its own</p>
 */
public final class SkillTriggerView {

    private final Function<String, String> displayNames;

    public SkillTriggerView(Function<String, String> displayNames) {
        this.displayNames = displayNames;
    }

    public String displayName(String triggerId) {
        if (triggerId == null || triggerId.isBlank()) {
            return "";
        }
        CoreTriggerKind kind = CoreTriggerKind.byId(triggerId);
        if (kind == null) {
            return "[" + triggerId + "]";
        }
        String resolved = displayNames.apply(kind.displayNameKey());
        return resolved == null || resolved.isBlank() ? "[" + triggerId + "]" : resolved;
    }

    public boolean enabled(String triggerId) {
        return EmakiCoreLibApi.builtinTriggerEnabled(triggerId);
    }

    public boolean activeBindable(String triggerId) {
        CoreTriggerKind kind = CoreTriggerKind.byId(triggerId);
        return kind != null
                && kind.category() == CoreTriggerCategory.ACTIVE
                && EmakiCoreLibApi.builtinTriggerEnabled(triggerId);
    }

    public List<CoreTriggerKind> enabledActiveKinds() {
        List<CoreTriggerKind> result = new ArrayList<>();
        for (CoreTriggerKind kind : CoreTriggerKind.values()) {
            if (kind.category() == CoreTriggerCategory.ACTIVE
                    && EmakiCoreLibApi.builtinTriggerEnabled(kind.id())) {
                result.add(kind);
            }
        }
        return result;
    }
}
