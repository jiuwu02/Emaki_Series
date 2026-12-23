package emaki.jiuwu.craft.item.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import emaki.jiuwu.craft.corelib.api.action.ActionContext;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.item.ConfiguredItemDefinition;
import emaki.jiuwu.craft.corelib.api.item.ItemBuildResult;
import emaki.jiuwu.craft.corelib.api.item.ItemComponentPatch;
import emaki.jiuwu.craft.corelib.api.assembly.ItemOperationEntry;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.assembly.ItemOperationLedger;
import emaki.jiuwu.craft.corelib.api.config.ConfigNodes;
import emaki.jiuwu.craft.corelib.api.expression.ExpressionEngine;
import emaki.jiuwu.craft.corelib.api.placeholder.PlaceholderRegistry;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.item.api.event.EmakiItemCreateEvent;
import emaki.jiuwu.craft.item.loader.EmakiItemLoader;
import emaki.jiuwu.craft.item.model.EmakiItemDefinition;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;

public final class EmakiItemFactory {

    public record CreateResult(ItemStack itemStack, boolean cancelled) {

        public static CreateResult created(ItemStack itemStack) {
            return new CreateResult(itemStack, false);
        }

        public static CreateResult cancelledResult() {
            return new CreateResult(null, true);
        }
    }

    private static final String DISPLAY_OPERATION_NAMESPACE = "emakiitem:item_display";
    private static final String SET_DISPLAY_OPERATION_NAMESPACE = "emakiitem:set_display";
    static final List<String> OWNED_DISPLAY_NAMESPACES = List.of(
            DISPLAY_OPERATION_NAMESPACE, SET_DISPLAY_OPERATION_NAMESPACE
    );
    private static final List<String> RANDOM_TYPES = List.of(
            "range", "uniform", "gaussian", "normal", "skew_normal", "triangle"
    );
    private static final List<String> PLAYER_TEXT_COMPONENTS = List.of(
            "minecraft:custom_name", "minecraft:item_name", "minecraft:lore"
    );

    private final EmakiItemLoader loader;
    private final EmakiItemIdResolver idResolver;
    private final EmakiItemPdcWriter pdcWriter;
    private final EmakiScheduling scheduling;
    private final ItemOperationLedger itemOperationLedger;
    private final EmakiItemEffectApplier effectApplier;
    private final ConcurrentHashMap<String, ItemStack> prototypeCache = new ConcurrentHashMap<>();

    public EmakiItemFactory(EmakiItemLoader loader, EmakiItemIdResolver idResolver, EmakiItemPdcWriter pdcWriter) {
        this(loader, idResolver, pdcWriter, null);
    }

    public EmakiItemFactory(EmakiItemLoader loader,
            EmakiItemIdResolver idResolver,
            EmakiItemPdcWriter pdcWriter,
            EmakiScheduling scheduling) {
        this(loader, idResolver, pdcWriter, scheduling, null);
    }

    public EmakiItemFactory(EmakiItemLoader loader,
            EmakiItemIdResolver idResolver,
            EmakiItemPdcWriter pdcWriter,
            EmakiScheduling scheduling,
            DebugLoggerAccess debugLogger) {
        this(loader, idResolver, pdcWriter, scheduling, debugLogger, null);
    }

    public EmakiItemFactory(EmakiItemLoader loader,
            EmakiItemIdResolver idResolver,
            EmakiItemPdcWriter pdcWriter,
            EmakiScheduling scheduling,
            DebugLoggerAccess debugLogger,
            EmakiItemEffectApplier effectApplier) {
        this(loader, idResolver, pdcWriter, scheduling, debugLogger, effectApplier, null);
    }

    public EmakiItemFactory(EmakiItemLoader loader,
            EmakiItemIdResolver idResolver,
            EmakiItemPdcWriter pdcWriter,
            EmakiScheduling scheduling,
            DebugLoggerAccess debugLogger,
            EmakiItemEffectApplier effectApplier,
            PlaceholderRegistry placeholderRegistry) {
        this.loader = loader;
        this.idResolver = idResolver;
        this.pdcWriter = pdcWriter;
        this.scheduling = scheduling;
        this.itemOperationLedger = new ItemOperationLedger(debugLogger, placeholderRegistry);
        this.effectApplier = effectApplier;
    }

    public ItemStack create(String id, int amount) {
        return createDetailed(id, amount).itemStack();
    }

    public ItemStack create(String id, int amount, Player player) {
        return createDetailed(id, amount, player).itemStack();
    }

    public CreateResult createDetailed(String id, int amount) {
        return createDetailed(id, amount, null);
    }

    public CreateResult createDetailed(String id, int amount, Player player) {
        EmakiItemDefinition definition = idResolver == null ? loader.get(id) : idResolver.resolveDefinition(id);
        if (definition == null) {
            return CreateResult.created(null);
        }
        ItemStack itemStack;
        if (definition.hasRandomElements() || (player != null && requiresPlayerContext(definition))) {
            itemStack = build(definition, player);
        } else {
            ItemStack prototype = prototypeCache.get(definition.id());
            if (prototype == null) {
                prototype = build(definition, null);
                if (prototype != null) {
                    prototypeCache.put(definition.id(), prototype.clone());
                }
            }
            itemStack = prototype == null ? null : prototype.clone();
        }
        if (itemStack == null) {
            return CreateResult.created(null);
        }

        int resolved = Math.max(1, amount);
        itemStack.setAmount(Math.max(1, Math.min(resolved, itemStack.getMaxStackSize())));
        return fireCreateEvent(definition.id(), itemStack.getAmount(), itemStack);
    }

    private CreateResult fireCreateEvent(String id, int amount, ItemStack itemStack) {
        if (scheduling == null || !scheduling.ownsGlobal()) {
            return CreateResult.created(itemStack);
        }
        EmakiItemCreateEvent event = new EmakiItemCreateEvent(id, amount, null, itemStack);
        Bukkit.getPluginManager().callEvent(event);
        return event.isCancelled() ? CreateResult.cancelledResult() : CreateResult.created(event.getResult());
    }

    public void clearCache() {
        prototypeCache.clear();
    }

    public ItemStack rebuildBase(EmakiItemDefinition definition, int amount) {
        return rebuildBase(definition, amount, null);
    }

    public ItemStack rebuildBase(EmakiItemDefinition definition, int amount, Player player) {
        if (definition == null) {
            return null;
        }
        ItemStack itemStack = build(definition, player);
        if (itemStack == null) {
            return null;
        }
        itemStack.setAmount(Math.max(1, Math.min(amount, itemStack.getMaxStackSize())));
        return itemStack;
    }

    private ItemStack build(EmakiItemDefinition definition, Player player) {
        PreparedBuild prepared = prepareBuild(definition, player);
        return prepared == null ? null : finishBuild(prepared.itemStack(), definition, prepared.variables());
    }

    PreparedBuild prepareBuild(EmakiItemDefinition definition) {
        return prepareBuild(definition, null);
    }

    PreparedBuild prepareBuild(EmakiItemDefinition definition, Player player) {
        if (definition == null) {
            return null;
        }
        Map<String, Object> variables = resolveBuildVariables(definition.variables(), player);
        ConfiguredItemDefinition resolvedDefinition = resolveItemDefinition(definition.itemDefinition(), variables, player).withAmount(1);
        ItemBuildResult result = EmakiCoreLibApi.createConfiguredItem(resolvedDefinition);
        if (!result.success() || result.itemStack() == null) {
            return null;
        }
        return new PreparedBuild(result.itemStack(), resolvedDefinition, variables);
    }

    ItemStack finishBuild(ItemStack itemStack,
            EmakiItemDefinition definition,
            Map<String, Object> variables) {
        if (itemStack == null || definition == null) {
            return null;
        }
        Map<String, Object> safeVariables = variables == null ? Map.of() : variables;
        pdcWriter.write(itemStack, definition, safeVariables);
        applyCustomEffects(itemStack, definition, safeVariables);
        applyDisplayActions(itemStack, definition, safeVariables);
        return itemStack;
    }

    FinishedBuild finishBuild(ItemStack itemStack,
            EmakiItemDefinition definition,
            Map<String, Object> variables,
            ItemOperationLedger.ReadResult readResult) {
        return finishBuild(itemStack, definition, variables, readResult, null);
    }

    FinishedBuild finishBuild(ItemStack itemStack,
            EmakiItemDefinition definition,
            Map<String, Object> variables,
            ItemOperationLedger.ReadResult readResult,
            ActionContext context) {
        ItemOperationLedger.ReadResult currentReadResult = readResult == null
                ? ItemOperationLedger.ReadResult.corrupt(List.of())
                : readResult;
        if (itemStack == null || definition == null || currentReadResult.corrupt()) {
            return new FinishedBuild(false, itemStack, currentReadResult);
        }
        Map<String, Object> safeVariables = variables == null ? Map.of() : variables;
        pdcWriter.write(itemStack, definition, safeVariables);
        applyCustomEffects(itemStack, definition, safeVariables);

        ItemOperationLedger.UpdateResult discarded = itemOperationLedger.discardNamespaces(
                itemStack, currentReadResult, OWNED_DISPLAY_NAMESPACES);
        if (!discarded.success()) {
            return new FinishedBuild(false, itemStack, discarded.readResult());
        }
        currentReadResult = discarded.readResult();
        if (!hasActions(definition.nameActions()) && !hasActions(definition.loreActions())) {
            return new FinishedBuild(true, itemStack, currentReadResult);
        }
        ItemOperationLedger.UpdateResult applied = context == null
                ? itemOperationLedger.apply(
                        itemStack,
                        currentReadResult,
                        "emakiitem:item_display:" + definition.id(),
                        DISPLAY_OPERATION_NAMESPACE,
                        definition.nameActions(),
                        definition.loreActions(),
                        safeVariables
                )
                : itemOperationLedger.apply(
                        context,
                        itemStack,
                        currentReadResult,
                        "emakiitem:item_display:" + definition.id(),
                        DISPLAY_OPERATION_NAMESPACE,
                        definition.nameActions(),
                        definition.loreActions(),
                        safeVariables
                );
        return new FinishedBuild(applied.success(), itemStack, applied.readResult());
    }

    private void applyCustomEffects(ItemStack itemStack,
            EmakiItemDefinition definition,
            Map<String, Object> variables) {
        if (effectApplier != null) {
            effectApplier.apply(itemStack, definition, variables);
        }
    }

    private void applyDisplayActions(ItemStack itemStack,
            EmakiItemDefinition definition,
            Map<String, Object> variables) {
        if (itemStack == null || definition == null
                || (!hasActions(definition.nameActions()) && !hasActions(definition.loreActions()))) {
            return;
        }
        itemOperationLedger.apply(
                itemStack,
                "emakiitem:item_display:" + definition.id(),
                DISPLAY_OPERATION_NAMESPACE,
                definition.nameActions(),
                definition.loreActions(),
                variables
        );
    }

    private boolean hasActions(Object raw) {
        if (raw == null) {
            return false;
        }
        if (raw instanceof Map<?, ?> map) {
            return !map.isEmpty();
        }
        if (raw instanceof Iterable<?> iterable) {
            return iterable.iterator().hasNext();
        }
        return Texts.isNotBlank(raw);
    }

    private Map<String, Object> resolveBuildVariables(Map<String, Object> rawVariables, Player player) {
        if (rawVariables == null || rawVariables.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> resolved = ExpressionEngine.resolveMixedVariables(rawVariables, Map.of(), player);
        return resolved.isEmpty() ? Map.of() : Map.copyOf(resolved);
    }

    private ConfiguredItemDefinition resolveItemDefinition(ConfiguredItemDefinition definition,
            Map<String, Object> variables,
            Player player) {
        if (definition == null) {
            return new ConfiguredItemDefinition(null, 1, Map.of());
        }
        Map<String, ItemComponentPatch> patches = new LinkedHashMap<>();
        definition.components().forEach((componentId, patch) -> patches.put(componentId,
                patch.operation() == ItemComponentPatch.Operation.SET
                        ? ItemComponentPatch.set(resolveComponentValue(componentId, patch.value(), variables, player))
                        : patch));
        String source = definition.source() == null
                ? null
                : Texts.formatTemplate(definition.source(), variables);
        return new ConfiguredItemDefinition(source, definition.amount(), patches);
    }

    private Object resolveComponentValue(String componentId, Object raw, Map<String, Object> variables, Player player) {
        if ("minecraft:custom_name".equals(componentId) || "minecraft:item_name".equals(componentId)) {
            return ExpressionEngine.evaluateStringConfig(raw, variables, player);
        }
        if ("minecraft:lore".equals(componentId)) {
            return ExpressionEngine.evaluateStringLinesConfig(raw, variables, player);
        }
        return resolvePlainValue(raw, variables, player);
    }

    private Object resolvePlainValue(Object raw, Map<String, Object> variables, Player player) {
        Object value = ConfigNodes.toPlainData(raw);
        if (value instanceof String text) {
            return Texts.formatTemplate(text, variables);
        }
        if (value instanceof Map<?, ?> map) {
            if (isRandomConfig(map)) {
                return ExpressionEngine.evaluateRandomConfig(map, variables);
            }
            Map<String, Object> resolved = new LinkedHashMap<>();
            map.forEach((key, nested) -> {
                if (key != null) {
                    resolved.put(String.valueOf(key), resolvePlainValue(nested, variables, player));
                }
            });
            return resolved;
        }
        if (value instanceof Iterable<?> iterable) {
            List<Object> resolved = new ArrayList<>();
            iterable.forEach(nested -> resolved.add(resolvePlainValue(nested, variables, player)));
            return resolved;
        }
        return value;
    }

    private boolean requiresPlayerContext(EmakiItemDefinition definition) {
        if (definition == null) {
            return false;
        }
        if (ExpressionEngine.containsPapi(definition.variables())) {
            return true;
        }
        Map<String, ItemComponentPatch> components = definition.itemDefinition().components();
        for (String componentId : PLAYER_TEXT_COMPONENTS) {
            ItemComponentPatch patch = components.get(componentId);
            if (patch != null && patch.operation() == ItemComponentPatch.Operation.SET
                    && ExpressionEngine.containsPapi(patch.value())) {
                return true;
            }
        }
        return false;
    }

    private boolean isRandomConfig(Map<?, ?> map) {
        String type = Texts.normalizeId(Texts.toStringSafe(map.get("type"))).replace('-', '_');
        return RANDOM_TYPES.contains(type);
    }

    record FinishedBuild(boolean success,
            ItemStack itemStack,
            ItemOperationLedger.ReadResult readResult) {

        FinishedBuild {
            readResult = readResult == null
                    ? ItemOperationLedger.ReadResult.corrupt(List.of())
                    : readResult;
        }

        List<ItemOperationEntry> entries() {
            return readResult.entries();
        }
    }

    record PreparedBuild(ItemStack itemStack,
            ConfiguredItemDefinition itemDefinition,
            Map<String, Object> variables) {
    }
}
