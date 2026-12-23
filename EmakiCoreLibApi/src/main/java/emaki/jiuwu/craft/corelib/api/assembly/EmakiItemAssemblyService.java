package emaki.jiuwu.craft.corelib.api.assembly;
import emaki.jiuwu.craft.corelib.api.assembly.AssemblyDataManager;
import emaki.jiuwu.craft.corelib.api.assembly.ItemOperationLedger;
import emaki.jiuwu.craft.corelib.api.assembly.ItemOperationReplayer;
import emaki.jiuwu.craft.corelib.api.assembly.ItemRenderService;
import emaki.jiuwu.craft.corelib.api.assembly.ItemLoreReconciler;
import emaki.jiuwu.craft.corelib.api.assembly.ItemOperationBaseView;
import emaki.jiuwu.craft.corelib.api.assembly.ItemPresentationSnapshot;

import emaki.jiuwu.craft.corelib.api.assembly.EmakiItemLayerCodecRegistry;

import emaki.jiuwu.craft.corelib.api.assembly.EmakiItemAssemblyRequest;

import emaki.jiuwu.craft.corelib.api.assembly.EmakiItemLayerSnapshot;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import emaki.jiuwu.craft.corelib.api.action.ActionContext;
import emaki.jiuwu.craft.corelib.api.async.AsyncTaskScheduler;
import emaki.jiuwu.craft.corelib.api.cache.CacheManager;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceRef;
import emaki.jiuwu.craft.corelib.api.item.ItemSourceService;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceUtil;
import emaki.jiuwu.craft.corelib.api.item.ItemTextBridge;
import emaki.jiuwu.craft.corelib.api.monitor.PerformanceMonitor;
import emaki.jiuwu.craft.corelib.api.placeholder.PlaceholderRegistry;
import emaki.jiuwu.craft.corelib.api.pdc.PdcPartition;
import emaki.jiuwu.craft.corelib.api.pdc.SignatureUtil;
import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import net.kyori.adventure.text.Component;
import emaki.jiuwu.craft.corelib.api.assembly.BaseNamePolicy;
import emaki.jiuwu.craft.corelib.api.assembly.EmakiStructuredPresentation;
import emaki.jiuwu.craft.corelib.api.assembly.ItemOperationEntry;
import emaki.jiuwu.craft.corelib.api.assembly.NamespaceRegistry;

public final class EmakiItemAssemblyService {

    private static final int CURRENT_SCHEMA_VERSION = 2;
    private static final int PREVIEW_CACHE_SIZE = 128;

    private static final long PREVIEW_CACHE_TTL_MILLIS = 30_000L;

    public static final PdcPartition ITEM_SET_PARTITION = new PdcPartition("emaki", "emakiitem");

    private final ItemSourceService itemSourceService;
    public final AssemblyDataManager dataManager;
    private final NamespaceRegistry namespaceRegistry;
    private final ItemRenderService itemRenderService;
    private final ItemOperationLedger operationLedger;
    private final ItemLoreReconciler loreReconciler = new ItemLoreReconciler();
    final CacheManager<String, ManagedProjection> previewCache =
            CacheManager.create(PREVIEW_CACHE_SIZE, PREVIEW_CACHE_TTL_MILLIS);
    public volatile AsyncConfig asyncConfig = new AsyncConfig(null, null, null, null);

    public EmakiItemAssemblyService(NamespaceRegistry namespaceRegistry,
            EmakiItemLayerCodecRegistry codecRegistry,
            ItemSourceService itemSourceService) {
        this(namespaceRegistry, codecRegistry, itemSourceService, null);
    }

    public EmakiItemAssemblyService(NamespaceRegistry namespaceRegistry,
            EmakiItemLayerCodecRegistry codecRegistry,
            ItemSourceService itemSourceService,
            DebugLoggerAccess debugLogger) {
        this(namespaceRegistry, codecRegistry, itemSourceService, debugLogger, null);
    }

    public EmakiItemAssemblyService(NamespaceRegistry namespaceRegistry,
            EmakiItemLayerCodecRegistry codecRegistry,
            ItemSourceService itemSourceService,
            DebugLoggerAccess debugLogger,
            PlaceholderRegistry placeholderRegistry) {
        this.namespaceRegistry = Objects.requireNonNull(namespaceRegistry, "namespaceRegistry");
        this.itemSourceService = Objects.requireNonNull(itemSourceService, "itemSourceService");
        this.dataManager = new AssemblyDataManager(namespaceRegistry, codecRegistry, debugLogger);
        this.itemRenderService = new ItemRenderService(namespaceRegistry);
        this.operationLedger = new ItemOperationLedger(debugLogger, placeholderRegistry);
    }

    public void configureAsync(AsyncTaskScheduler asyncTaskScheduler,
            EmakiScheduling scheduling,
            Plugin executionOwner,
            PerformanceMonitor performanceMonitor) { new EmakiItemAssemblyServiceDelegate(this).configureAsync(asyncTaskScheduler, scheduling, executionOwner, performanceMonitor); }

    public ItemStack preview(EmakiItemAssemblyRequest request) {
        return preview(request, (ActionContext) null);
    }

    public ItemStack preview(EmakiItemAssemblyRequest request, ActionContext actionContext) {
        return preview(request, "direct", null, actionContext);
    }

    public ItemStack preview(EmakiItemAssemblyRequest request, String debugTarget, DebugLoggerAccess debugLogger) {
        return preview(request, debugTarget, debugLogger, (ActionContext) null);
    }

    public ItemStack preview(EmakiItemAssemblyRequest request,
            String debugTarget,
            DebugLoggerAccess debugLogger,
            ActionContext actionContext) {
        return preview(request, debugTarget, debugLogger, null, actionContext);
    }

    public ItemStack preview(EmakiItemAssemblyRequest request, ItemOperationLedger.ReadResult readResult) {
        return preview(request, readResult, null);
    }

    public ItemStack preview(EmakiItemAssemblyRequest request,
            ItemOperationLedger.ReadResult readResult,
            ActionContext actionContext) {
        return preview(request, "direct", null, readResult, actionContext);
    }

    private ItemStack preview(EmakiItemAssemblyRequest request,
                              String debugTarget,
                              DebugLoggerAccess debugLogger,
                              ItemOperationLedger.ReadResult suppliedReadResult,
                              ActionContext actionContext) {
        return measure("assembly-preview", () -> {
            ItemStack existingItem = request == null ? null : request.existingItem();
            ItemOperationLedger.ReadResult readResult = existingItem == null
                    ? ItemOperationLedger.ReadResult.absent()
                    : suppliedReadResult == null ? operationLedger.read(existingItem) : suppliedReadResult;
            UUID playerId = request == null ? null : request.feedbackPlayerId();
            boolean debugEnabled = debugLogger != null && debugLogger.shouldLog("forge", playerId);
            if (debugEnabled) {
                Map<String, Object> replacements = debugReplacements(
                        "target", debugTarget,
                        "request_layers", request == null ? List.of() : request.layerSnapshots().stream()
                                .map(EmakiItemLayerSnapshot::namespaceId).toList(),
                        "removed", request == null ? List.of() : request.removedNamespaceIds()
                );
                putItemState(replacements, existingItem, readResult);
                debugAssembly(debugLogger, playerId, "common.assembly.input", replacements);
            }

            AssemblyContext context = resolveContext(request, readResult);
            if (context == null || context.baseSource() == null) {
                if (debugEnabled) {
                    debugAssembly(debugLogger, playerId, "common.assembly.output_no_context",
                            debugReplacements("target", debugTarget));
                }
                return null;
            }
            if (debugEnabled) {
                debugAssembly(debugLogger, playerId, "common.assembly.context", debugReplacements(
                        "target", debugTarget,
                        "base", ItemSourceUtil.toShorthand(context.baseSource()),
                        "amount", context.amount(),
                        "base_lore", context.baseLore().size(),
                        "active_layers", context.activeLayers(),
                        "previous_layers", context.previousActiveLayers(),
                        "operations", operationIds(context.operationEntries()),
                        "assembly_signature", context.assemblySignature()
                ));
            }

            String source = "cache";
            ManagedProjection managed = previewCache.get(context.assemblySignature());
            if (managed != null) {
                managed = managed.copy();
                if (!managedCacheValid(managed, context)) {
                    previewCache.invalidate(context.assemblySignature());
                    managed = null;
                    source = "render_after_invalid_cache";
                }
            }
            if (managed == null) {
                if (!"render_after_invalid_cache".equals(source)) {
                    source = "render";
                }
                managed = renderManagedProjection(context);
                if (managed == null || !managedCacheValid(managed, context)) {
                    if (debugEnabled) {
                        debugAssembly(debugLogger, playerId, "common.assembly.output_render_invalid",
                                debugReplacements(
                                        "target", debugTarget,
                                        "expected", operationIds(context.operationEntries())
                                ));
                    }
                    return null;
                }
                previewCache.put(context.assemblySignature(), managed.copy());
            }

            ItemStack result = commitInstance(context, managed);
            if (result == null) {
                if (debugEnabled) {
                    debugAssembly(debugLogger, playerId, "common.assembly.output_commit_failed",
                            debugReplacements("target", debugTarget));
                }
                return null;
            }
            if (debugEnabled) {
                Map<String, Object> replacements = debugReplacements(
                        "target", debugTarget,
                        "source", source
                );
                putItemState(replacements, result, managed.readResult());
                debugAssembly(debugLogger, playerId, "common.assembly.output", replacements);
            }
            return result;
        });
    }

    public CompletableFuture<ItemStack> previewAsync(EmakiItemAssemblyRequest request) {
        return previewAsync(request, null);
    }

    public CompletableFuture<ItemStack> previewAsync(EmakiItemAssemblyRequest request, ActionContext actionContext) {
        AsyncConfig config = asyncConfig;
        if (config.scheduler() == null) {
            return CompletableFuture.completedFuture(preview(request, actionContext));
        }
        CompletableFuture<ItemStack> rendered = config.scheduler().supplyAsync(
                "assembly-preview",
                AsyncTaskScheduler.TaskPriority.NORMAL,
                10_000L,
                () -> preview(request, actionContext));
        if (config.scheduling() == null || config.executionOwner() == null) {
            return rendered.thenApply(itemStack -> itemStack == null ? null : itemStack.clone());
        }
        return rendered.thenCompose(itemStack -> config.scheduling().submitGlobal(
                config.executionOwner(),
                () -> itemStack == null ? null : itemStack.clone()));
    }

    public ItemStack rebuild(ItemStack itemStack) {
        return rebuild(itemStack, null);
    }

    public ItemStack rebuild(ItemStack itemStack, ActionContext actionContext) {
        if (!isEmakiItem(itemStack)) {
            return itemStack == null ? null : itemStack.clone();
        }
        return preview(new EmakiItemAssemblyRequest(null, 0, itemStack, List.of()), actionContext);
    }

    public ItemStack give(Player player, EmakiItemAssemblyRequest request) {
        return give(player, request, null);
    }

    public ItemStack give(Player player, EmakiItemAssemblyRequest request, ActionContext actionContext) {
        EmakiItemAssemblyRequest effectiveRequest = request == null
                ? null
                : request.withFeedbackPlayerId(player == null ? null : player.getUniqueId());
        ItemStack itemStack = preview(effectiveRequest, actionContext);
        if (player == null || itemStack == null) {
            return itemStack;
        }
        deliverToPlayer(player, itemStack);
        return itemStack;
    }

    public CompletableFuture<ItemStack> giveAsync(Player player, EmakiItemAssemblyRequest request) {
        return giveAsync(player, request, null);
    }

    public CompletableFuture<ItemStack> giveAsync(Player player,
            EmakiItemAssemblyRequest request,
            ActionContext actionContext) {
        EmakiItemAssemblyRequest effectiveRequest = request == null
                ? null
                : request.withFeedbackPlayerId(player == null ? null : player.getUniqueId());
        return previewAsync(effectiveRequest, actionContext)
                .thenCompose(itemStack -> deliverToPlayerAsync(player, itemStack));
    }

    public boolean isEmakiItem(ItemStack itemStack) { return new EmakiItemAssemblyServiceDelegate(this).isEmakiItem(itemStack); }

    public ItemSourceRef readBaseSource(ItemStack itemStack) { return new EmakiItemAssemblyServiceDelegate(this).readBaseSource(itemStack); }

    public int readBaseAmount(ItemStack itemStack) { return new EmakiItemAssemblyServiceDelegate(this).readBaseAmount(itemStack); }

    public List<String> readActiveLayers(ItemStack itemStack) { return new EmakiItemAssemblyServiceDelegate(this).readActiveLayers(itemStack); }

    public Map<String, EmakiItemLayerSnapshot> readLayerSnapshots(ItemStack itemStack) { return new EmakiItemAssemblyServiceDelegate(this).readLayerSnapshots(itemStack); }

    public EmakiItemLayerSnapshot readLayerSnapshot(ItemStack itemStack, String namespaceId) { return new EmakiItemAssemblyServiceDelegate(this).readLayerSnapshot(itemStack, namespaceId); }

    public ItemStack removeLayer(ItemStack itemStack, String namespaceId) {
        return removeLayer(itemStack, namespaceId, null);
    }

    public ItemStack removeLayer(ItemStack itemStack, String namespaceId, ActionContext actionContext) {
        if (itemStack == null || !isEmakiItem(itemStack)) {
            return itemStack == null ? null : itemStack.clone();
        }
        return preview(new EmakiItemAssemblyRequest(null, 0, itemStack, List.of(), List.of(namespaceId)),
                actionContext);
    }

    public ItemStack removeLayers(ItemStack itemStack, List<String> namespaceIds) {
        return removeLayers(itemStack, namespaceIds, null);
    }

    public ItemStack removeLayers(ItemStack itemStack, List<String> namespaceIds, ActionContext actionContext) {
        if (itemStack == null || !isEmakiItem(itemStack)) {
            return itemStack == null ? null : itemStack.clone();
        }
        return preview(new EmakiItemAssemblyRequest(null, 0, itemStack, List.of(), namespaceIds), actionContext);
    }

    public void clearPreviewCache() { new EmakiItemAssemblyServiceDelegate(this).clearPreviewCache(); }

    private CompletableFuture<ItemStack> deliverToPlayerAsync(Player player, ItemStack itemStack) {
        if (player == null || itemStack == null) {
            return CompletableFuture.completedFuture(itemStack);
        }
        AsyncConfig config = asyncConfig;
        if (config.scheduling() == null || config.executionOwner() == null) {
            if (config.scheduler() != null) {
                return CompletableFuture.failedFuture(new RejectedExecutionException(
                        "异步物品组装投递需要调度 facade 与所属插件."));
            }
            deliverToPlayer(player, itemStack);
            return CompletableFuture.completedFuture(itemStack);
        }
        CompletableFuture<ItemStack> future = new CompletableFuture<>();
        Runnable retired = () -> future.completeExceptionally(new RejectedExecutionException(
                "物品组装投递目标在物品送达前已退役."));
        try {
            TaskToken token = config.scheduling().runForEntity(config.executionOwner(), player, () -> {
                try {
                    deliverToPlayer(player, itemStack);
                    future.complete(itemStack);
                } catch (Throwable throwable) {
                    future.completeExceptionally(throwable);
                }
            }, retired);
            if (token == null || token == TaskToken.UNAVAILABLE) {
                retired.run();
            }
        } catch (Throwable throwable) {
            future.completeExceptionally(throwable);
        }
        return future;
    }

    private void deliverToPlayer(Player player, ItemStack itemStack) { new EmakiItemAssemblyServiceDelegate(this).deliverToPlayer(player, itemStack); }

    AssemblyContext resolveContext(EmakiItemAssemblyRequest request,
                                           ItemOperationLedger.ReadResult suppliedReadResult) {
        if (request == null) {
            return null;
        }
        ItemStack existingItem = request.existingItem();
        ItemOperationLedger.ReadResult readResult = suppliedReadResult == null
                ? ItemOperationLedger.ReadResult.corrupt(List.of())
                : suppliedReadResult;
        if (readResult.corrupt()) {
            return null;
        }
        boolean existingIsEmakiItem = existingItem != null && dataManager.isEmakiItem(existingItem);
        List<ItemOperationEntry> operationEntries = readResult.entries();
        Map<String, EmakiItemLayerSnapshot> mergedLayers = new LinkedHashMap<>();
        Map<String, EmakiItemLayerSnapshot> storedLayers = Map.of();
        List<String> previousActiveLayers = List.of();

        ItemSourceRef storedBaseSource = existingIsEmakiItem ? dataManager.readBaseSource(existingItem) : null;
        int storedAmount = existingIsEmakiItem
                ? dataManager.readBaseAmount(existingItem)
                : existingItem == null ? 1 : Math.max(1, existingItem.getAmount());
        String storedBaseCustomName = existingIsEmakiItem ? dataManager.readBaseCustomName(existingItem) : "";
        List<String> storedBaseLore = existingIsEmakiItem ? safeLore(dataManager.readBaseLore(existingItem)) : List.of();

        ItemSourceRef baseSource = request.baseSource() != null ? request.baseSource() : storedBaseSource;
        int amount = request.amount() > 0 ? request.amount() : storedAmount;
        String baseCustomName;
        List<String> baseLore;
        ItemPresentationSnapshot previousPresentation;

        if (existingIsEmakiItem) {
            previousActiveLayers = dataManager.readActiveLayers(existingItem);
            storedLayers = dataManager.readLayerSnapshots(existingItem);
            mergedLayers.putAll(storedLayers);
            baseCustomName = storedBaseCustomName;
            baseLore = storedBaseLore;
            previousPresentation = dataManager.readPresentationSnapshot(existingItem);
            if (previousPresentation == null) {
                previousPresentation = renderPresentationSnapshot(
                        storedBaseSource,
                        storedAmount,
                        storedBaseCustomName,
                        storedBaseLore,
                        storedLayers,
                        operationEntries
                );
                if (previousPresentation == null) {
                    return null;
                }
            }
        } else if (existingItem != null && !operationEntries.isEmpty()) {
            ItemOperationBaseView baseView = operationLedger.resolveBaseView(existingItem, operationEntries);
            baseCustomName = baseView.customName();
            baseLore = baseView.lore();
            ItemOperationReplayer.ReplayResult projection = operationLedger.renderFromBase(
                    existingItem,
                    baseView,
                    operationEntries
            );
            previousPresentation = capturePresentation(projection.itemStack());
            if (previousPresentation == null) {
                return null;
            }
        } else {
            baseCustomName = currentCustomName(existingItem);
            baseLore = currentLore(existingItem);
            previousPresentation = existingItem == null
                    ? new ItemPresentationSnapshot("", List.of())
                    : new ItemPresentationSnapshot(baseCustomName, baseLore);
        }

        if (baseSource == null && existingItem != null && !existingItem.getType().isAir()) {
            baseSource = itemSourceService.identifyItem(existingItem);
        }
        if (baseSource == null) {
            return null;
        }

        boolean previousManagedNameOverlay = hasManagedNameOverlay(storedLayers, operationEntries);
        for (String namespaceId : request.removedNamespaceIds()) {
            mergedLayers.remove(Texts.normalizeId(namespaceId));
        }
        for (EmakiItemLayerSnapshot snapshot : request.layerSnapshots()) {
            if (snapshot == null || Texts.isBlank(snapshot.namespaceId())) {
                continue;
            }
            mergedLayers.put(Texts.normalizeId(snapshot.namespaceId()), snapshot);
        }

        List<String> activeLayers = namespaceRegistry.orderNamespaces(mergedLayers.keySet());
        Map<String, EmakiItemLayerSnapshot> orderedLayers = new LinkedHashMap<>();
        for (String namespaceId : activeLayers) {
            EmakiItemLayerSnapshot snapshot = mergedLayers.get(namespaceId);
            if (snapshot != null) {
                orderedLayers.put(namespaceId, snapshot);
            }
        }
        boolean commitAssembly = existingIsEmakiItem
                || Texts.isNotBlank(baseCustomName)
                || !baseLore.isEmpty()
                || !operationEntries.isEmpty()
                || !orderedLayers.isEmpty();
        boolean assemblyNameOverlay = hasAssemblyNameOverlay(orderedLayers);
        boolean managedNameOverlay = assemblyNameOverlay || hasOperationNameOverlay(operationEntries);
        String signature = SignatureUtil.stableSignature(List.of(
                ItemSourceUtil.toShorthand(baseSource),
                Math.max(1, amount),
                baseCustomName,
                baseLore,
                orderedLayers.values().stream().map(EmakiItemLayerSnapshot::toMap).toList(),
                operationEntries.stream().map(ItemOperationEntry::toMap).toList()
        ));
        return new AssemblyContext(
                existingItem,
                existingIsEmakiItem,
                baseSource,
                Math.max(1, amount),
                baseCustomName,
                baseLore,
                orderedLayers,
                activeLayers,
                previousActiveLayers,
                operationEntries,
                previousPresentation,
                previousManagedNameOverlay,
                assemblyNameOverlay,
                managedNameOverlay,
                commitAssembly,
                signature
        );
    }

    ManagedProjection renderManagedProjection(AssemblyContext context) {
        ItemStack itemStack = itemSourceService.createItem(context.baseSource(), context.amount());
        if (itemStack == null) {
            return null;
        }
        applyBaseLore(itemStack, context.baseLore());
        itemRenderService.renderItem(
                itemStack,
                context.layerSnapshots().values(),
                baseNameOverride(context.baseCustomName())
        );
        List<ItemOperationEntry> refreshedEntries = operationLedger.replay(itemStack, context.operationEntries());
        ItemOperationLedger.ReadResult refreshedReadResult = ItemOperationLedger.ReadResult.valid(refreshedEntries);
        ItemPresentationSnapshot snapshot = capturePresentation(itemStack, context.assemblyNameOverlay());
        if (snapshot == null) {
            return null;
        }
        if (context.commitAssembly()) {
            dataManager.writeAssemblyData(
                    itemStack,
                    CURRENT_SCHEMA_VERSION,
                    context.baseSource(),
                    context.amount(),
                    context.baseCustomName(),
                    context.baseLore(),
                    context.activeLayers(),
                    context.previousActiveLayers(),
                    context.assemblySignature(),
                    context.layerSnapshots().values()
            );
            operationLedger.replaceAll(itemStack, refreshedEntries);
            if (!dataManager.writePresentationSnapshot(itemStack, snapshot)) {
                return null;
            }
        }
        return new ManagedProjection(itemStack, refreshedReadResult);
    }

    ItemStack commitInstance(AssemblyContext context, ManagedProjection managedProjection) {
        if (managedProjection == null || managedProjection.itemStack() == null
                || managedProjection.readResult().corrupt()) {
            return null;
        }
        ItemStack managedItem = managedProjection.itemStack();
        ItemStack result = managedItem.clone();
        ItemPresentationSnapshot managedSnapshot = capturePresentation(
                managedItem,
                context.assemblyNameOverlay()
        );
        if (managedSnapshot == null) {
            return null;
        }
        ItemOperationLedger.ReadResult managedReadResult = managedProjection.readResult();
        List<ItemOperationEntry> managedEntries = managedReadResult.entries();
        Set<String> knownLayerNamespaces = new LinkedHashSet<>(context.previousActiveLayers());
        knownLayerNamespaces.addAll(context.activeLayers());
        Set<NamespacedKey> expectedNonOwnedKeys = dataManager.nonOwnedKeys(
                context.existingItem(),
                knownLayerNamespaces
        );

        ItemLoreReconciler.Reconciliation reconciliation = context.existingItem() == null
                ? new ItemLoreReconciler.Reconciliation(managedSnapshot.lore(), List.of(), List.of())
                : loreReconciler.reconcile(
                        context.previousPresentation().lore(),
                        currentLore(context.existingItem()),
                        managedSnapshot.lore()
                );
        if (!loreReconciler.preservesExternalProjection(
                managedSnapshot.lore(),
                reconciliation.lore(),
                reconciliation.externalLines())) {
            return null;
        }
        ItemOperationLedger.CustomNameUpdate customNameUpdate = context.existingItem() == null
                ? new ItemOperationLedger.CustomNameUpdate(managedSnapshot.customName(), false, "")
                : operationLedger.prepareCustomNameUpdate(
                        context.existingItem(),
                        context.previousPresentation().customName(),
                        managedSnapshot.customName(),
                        context.previousManagedNameOverlay(),
                        context.managedNameOverlay()
                );

        dataManager.copyPersistentDataForCommit(context.existingItem(), result);
        if (context.commitAssembly()) {
            dataManager.writeAssemblyData(
                    result,
                    CURRENT_SCHEMA_VERSION,
                    context.baseSource(),
                    context.amount(),
                    context.baseCustomName(),
                    context.baseLore(),
                    context.activeLayers(),
                    context.previousActiveLayers(),
                    context.assemblySignature(),
                    context.layerSnapshots().values()
            );
            operationLedger.replaceAll(result, managedEntries);
            if (!dataManager.writePresentationSnapshot(result, managedSnapshot)) {
                return null;
            }
        }
        if (!writeDisplay(result, customNameUpdate.customName(), reconciliation.lore())) {
            return null;
        }
        operationLedger.writeCustomNameUpdate(result, customNameUpdate);
        return validateCommit(
                context,
                result,
                managedSnapshot,
                managedReadResult,
                expectedNonOwnedKeys,
                reconciliation
        ) ? result : null;
    }

    boolean validateCommit(AssemblyContext context,
            ItemStack result,
            ItemPresentationSnapshot managedSnapshot,
            ItemOperationLedger.ReadResult managedReadResult,
            Set<NamespacedKey> expectedNonOwnedKeys,
            ItemLoreReconciler.Reconciliation reconciliation) {
        if (!dataManager.containsKeys(result, expectedNonOwnedKeys)) {
            return false;
        }
        if (!loreReconciler.preservesExternalProjection(
                managedSnapshot.lore(),
                currentLore(result),
                reconciliation.externalLines())) {
            return false;
        }
        if (!context.commitAssembly()) {
            return true;
        }
        if (!context.baseSource().equals(dataManager.readBaseSource(result))) {
            return false;
        }
        if (!context.activeLayers().equals(dataManager.readActiveLayers(result))) {
            return false;
        }
        if (managedReadResult == null || managedReadResult.corrupt()) {
            return false;
        }
        return managedSnapshot.equals(dataManager.readPresentationSnapshot(result));
    }

    boolean managedCacheValid(ManagedProjection managedProjection, AssemblyContext context) {
        if (managedProjection == null || managedProjection.itemStack() == null
                || managedProjection.readResult().corrupt()
                || !operationIdentities(context.operationEntries()).equals(
                        operationIdentities(managedProjection.readResult().entries()))) {
            return false;
        }
        return !context.commitAssembly()
                || dataManager.readPresentationSnapshot(managedProjection.itemStack()) != null;
    }

    private ItemPresentationSnapshot renderPresentationSnapshot(ItemSourceRef baseSource,
            int amount,
            String baseCustomName,
            List<String> baseLore,
            Map<String, EmakiItemLayerSnapshot> layers,
            List<ItemOperationEntry> operationEntries) {
        if (baseSource == null) {
            return null;
        }
        ItemStack itemStack = itemSourceService.createItem(baseSource, Math.max(1, amount));
        if (itemStack == null) {
            return null;
        }
        applyBaseLore(itemStack, baseLore);
        itemRenderService.renderItem(
                itemStack,
                layers == null ? List.of() : layers.values(),
                baseNameOverride(baseCustomName)
        );
        operationLedger.replay(itemStack, operationEntries);
        return capturePresentation(itemStack, hasAssemblyNameOverlay(layers));
    }

    private ItemPresentationSnapshot capturePresentation(ItemStack itemStack) {
        return capturePresentation(itemStack, false);
    }

    private ItemPresentationSnapshot capturePresentation(ItemStack itemStack, boolean assemblyNameOverlay) {
        if (itemStack == null || itemStack.getType().isAir()) {
            return null;
        }
        return new ItemPresentationSnapshot(
                currentCustomName(itemStack),
                currentLore(itemStack),
                assemblyNameOverlay
        );
    }

    private boolean hasManagedNameOverlay(Map<String, EmakiItemLayerSnapshot> layers,
            List<ItemOperationEntry> operationEntries) {
        return hasAssemblyNameOverlay(layers) || hasOperationNameOverlay(operationEntries);
    }

    private boolean hasAssemblyNameOverlay(Map<String, EmakiItemLayerSnapshot> layers) { return new EmakiItemAssemblyServiceDelegate(this).hasAssemblyNameOverlay(layers); }

    private boolean hasOperationNameOverlay(List<ItemOperationEntry> operationEntries) { return new EmakiItemAssemblyServiceDelegate(this).hasOperationNameOverlay(operationEntries); }

    private boolean writeDisplay(ItemStack itemStack, String customName, List<String> lore) { return new EmakiItemAssemblyServiceDelegate(this).writeDisplay(itemStack, customName, lore); }

    private void applyBaseLore(ItemStack itemStack, List<String> baseLore) { new EmakiItemAssemblyServiceDelegate(this).applyBaseLore(itemStack, baseLore); }

    private Component baseNameOverride(String baseCustomName) { return new EmakiItemAssemblyServiceDelegate(this).baseNameOverride(baseCustomName); }

    private List<String> currentLore(ItemStack itemStack) { return new EmakiItemAssemblyServiceDelegate(this).currentLore(itemStack); }

    private String currentCustomName(ItemStack itemStack) { return new EmakiItemAssemblyServiceDelegate(this).currentCustomName(itemStack); }

    private List<String> operationIds(List<ItemOperationEntry> entries) { return new EmakiItemAssemblyServiceDelegate(this).operationIds(entries); }

    public List<String> operationIdentities(List<ItemOperationEntry> entries) { return new EmakiItemAssemblyServiceDelegate(this).operationIdentities(entries); }

    private List<String> safeLore(List<String> lore) { return new EmakiItemAssemblyServiceDelegate(this).safeLore(lore); }

    private void debugAssembly(DebugLoggerAccess debugLogger,
                               UUID playerId,
                               String langKey,
                               Map<String, ?> replacements) { new EmakiItemAssemblyServiceDelegate(this).debugAssembly(debugLogger, playerId, langKey, replacements); }

    private Map<String, Object> debugReplacements(Object... entries) { return new EmakiItemAssemblyServiceDelegate(this).debugReplacements(entries); }

    private void putItemState(Map<String, Object> replacements,
                              ItemStack itemStack,
                              ItemOperationLedger.ReadResult readResult) {
        boolean empty = itemStack == null || itemStack.getType().isAir();
        replacements.put("item_empty", empty);
        if (empty) {
            replacements.put("item_type", "");
            replacements.put("item_lore_lines", 0);
            replacements.put("item_set_signature", "");
            replacements.put("item_set_lore_lines", "");
            replacements.put("item_operations", List.of());
            return;
        }
        ItemMeta itemMeta = itemStack.getItemMeta();
        replacements.put("item_type", itemStack.getType());
        replacements.put("item_lore_lines", currentLore(itemStack).size());
        replacements.put("item_set_signature", pdcString(itemMeta, "set_signature"));
        replacements.put("item_set_lore_lines", Objects.toString(pdcInteger(itemMeta, "set_lore_lines"), ""));
        replacements.put("item_operations", readResult == null || readResult.corrupt()
                ? "corrupt"
                : operationIds(readResult.entries()));
    }

    private String pdcString(ItemMeta itemMeta, String field) { return new EmakiItemAssemblyServiceDelegate(this).pdcString(itemMeta, field); }

    private Integer pdcInteger(ItemMeta itemMeta, String field) {
        if (itemMeta == null || Texts.isBlank(field)) {
            return null;
        }
        PersistentDataContainer container = itemMeta.getPersistentDataContainer();
        return container.get(ITEM_SET_PARTITION.key(field), PersistentDataType.INTEGER);
    }

    <T> T measure(String metricKey, SupplierWithException<T> supplier) { return new EmakiItemAssemblyServiceDelegate(this).measure(metricKey, supplier); }

    @FunctionalInterface
    public interface SupplierWithException<T> {
        T get() throws Exception;
    }

    public record AsyncConfig(AsyncTaskScheduler scheduler,
            EmakiScheduling scheduling,
            Plugin executionOwner,
            PerformanceMonitor monitor) {
    }

    public record ManagedProjection(ItemStack itemStack, ItemOperationLedger.ReadResult readResult) {

        public ManagedProjection {
            readResult = readResult == null
                    ? ItemOperationLedger.ReadResult.corrupt(List.of())
                    : readResult;
        }

        ManagedProjection copy() {
            return new ManagedProjection(itemStack == null ? null : itemStack.clone(), readResult);
        }
    }

    public record AssemblyContext(ItemStack existingItem,
            boolean existingIsEmakiItem,
            ItemSourceRef baseSource,
            int amount,
            String baseCustomName,
            List<String> baseLore,
            Map<String, EmakiItemLayerSnapshot> layerSnapshots,
            List<String> activeLayers,
            List<String> previousActiveLayers,
            List<ItemOperationEntry> operationEntries,
            ItemPresentationSnapshot previousPresentation,
            boolean previousManagedNameOverlay,
            boolean assemblyNameOverlay,
            boolean managedNameOverlay,
            boolean commitAssembly,
            String assemblySignature) {
    }
}
