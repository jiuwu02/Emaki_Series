package emaki.jiuwu.craft.corelib.api.trigger;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Callback invoked when a subscribed built-in trigger fires
 *
 * <p>The context carries no live entity reference: only the acting player's {@link UUID} and string
 * variables. A pipeline may be compiled long before it runs, and a live entity held in a context key
 * cannot be collected</p>
 *
 * <p>Built-in triggers fill the first four fields; an action trigger declared by a plugin may also
 * supply an owner-defined {@code scope} so a subscriber can filter by the owning moment</p>
 *
 * <h2>Cancellation</h2>
 * <p>When the subscription declared {@code cancelable} and the trigger is {@link
 * CoreTriggerCategory#ACTIVE}, EmakiCoreLib waits for the returned future within the same tick before
 * deciding whether to cancel the original Bukkit event. Returning {@code true} cancels it. A future
 * that does not complete in time is treated as "do not cancel" and logged at debug level, because
 * cancelling after other listeners already ran would be unreliable</p>
 */
@FunctionalInterface
public interface CoreTriggerHandler {

    /**
     * Handles one firing of the subscribed trigger
     *
     * @param context what fired, for whom, with what values
     * @return a future completing with whether the original event should be cancelled
     */
    @NotNull
    CompletableFuture<Boolean> handle(@NotNull CoreTriggerContext context);

    /**
     * What one trigger firing carries
     *
     * @param triggerId bare built-in id, or the namespaced id of an action trigger
     * @param playerId acting player's unique id, or {@code null} for a server-side moment
     * @param targetId target entity's unique id, or {@code null} when the moment has no entity target
     * @param variables values readable as {@code %var.name%}; keys are used verbatim
     * @param scope owner-defined dispatch scope, empty when the trigger supplies none
     */
    record CoreTriggerContext(@NotNull String triggerId,
            @Nullable UUID playerId,
            @Nullable UUID targetId,
            @NotNull Map<String, String> variables,
            @NotNull String scope) {

        /** Variable key carrying the aimed or hit entity's unique id */
        public static final String TARGET_UUID = "target_uuid";

        /** Variable key carrying the aimed or hit entity's type name */
        public static final String TARGET_TYPE = "target_type";

        public CoreTriggerContext {
            triggerId = triggerId == null ? "" : triggerId;
            variables = variables == null ? Map.of() : Map.copyOf(variables);
            scope = scope == null ? "" : scope.trim();
        }

        /**
         * Creates a context without an owner-defined scope
         *
         * @param triggerId bare built-in id, or the namespaced id of an action trigger
         * @param playerId acting player's unique id, or {@code null}
         * @param targetId target entity's unique id, or {@code null}
         * @param variables values readable as {@code %var.name%}
         */
        public CoreTriggerContext(String triggerId, UUID playerId, UUID targetId,
                Map<String, String> variables) {
            this(triggerId, playerId, targetId, variables, "");
        }

        /** {@return one variable's value, or an empty string when absent} */
        public @NotNull String variable(@Nullable String name) {
            if (name == null) {
                return "";
            }
            String value = variables.get(name);
            return value == null ? "" : value;
        }

        /**
         * Returns a copy carrying the target reference
         *
         * <p>The target travels as a {@link UUID} and coordinates rather than a live entity, so a
         * context that outlives the firing moment holds nothing the server cannot collect. A
         * subscriber resolves it back to an entity when it needs one</p>
         *
         * @param entityId target entity's unique id, or {@code null} when the moment has no entity target
         * @param values   extra variables describing the target, such as its type and coordinates
         * @return a new context
         */
        public @NotNull CoreTriggerContext withTarget(@Nullable UUID entityId,
                @Nullable Map<String, String> values) {
            Map<String, String> merged = new LinkedHashMap<>(variables);
            if (values != null) {
                merged.putAll(values);
            }
            return new CoreTriggerContext(triggerId, playerId, entityId, merged, scope);
        }
    }
}
