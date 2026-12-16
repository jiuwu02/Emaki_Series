package emaki.jiuwu.craft.corelib.apiimpl;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.async.AsyncFailures;
import emaki.jiuwu.craft.corelib.api.condition.CoreCondition;
import emaki.jiuwu.craft.corelib.api.condition.CoreConditionRegistration;
import emaki.jiuwu.craft.corelib.api.diagnostics.CoreDiagnosticMessages;
import emaki.jiuwu.craft.corelib.api.diagnostics.CoreDiagnosticRegistration;
import emaki.jiuwu.craft.corelib.EmakiCoreLibPlugin;
import emaki.jiuwu.craft.corelib.action.pipeline.registry.RegisteredTrigger;
import emaki.jiuwu.craft.corelib.action.pipeline.registry.StageRegistry;
import emaki.jiuwu.craft.corelib.service.DiagnosticMessageRegistry;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.action.CoreActionFailureKind;
import emaki.jiuwu.craft.corelib.api.action.CoreActionGate;
import emaki.jiuwu.craft.corelib.api.action.CoreActionKeys;
import emaki.jiuwu.craft.corelib.api.action.CoreActionSource;
import emaki.jiuwu.craft.corelib.api.action.CoreActionStage;
import emaki.jiuwu.craft.corelib.api.action.CoreActionSubject;
import emaki.jiuwu.craft.corelib.api.action.CoreActionTrigger;
import emaki.jiuwu.craft.corelib.api.action.CoreStageKind;
import emaki.jiuwu.craft.corelib.api.action.CoreStageRebuildRegistration;
import emaki.jiuwu.craft.corelib.api.action.CoreStageRegistration;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetCondition;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetIdentityProvider;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetRegistration;
import emaki.jiuwu.craft.corelib.api.action.CoreTriggerDispatch;
import emaki.jiuwu.craft.corelib.api.action.CoreTriggerRegistration;
import emaki.jiuwu.craft.corelib.api.trigger.CoreCronSubscription;
import emaki.jiuwu.craft.corelib.api.trigger.CoreDeathContextProvider;
import emaki.jiuwu.craft.corelib.api.trigger.CoreDeathContextRegistration;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerHandler;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerKind;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerSubscription;
import emaki.jiuwu.craft.corelib.trigger.BuiltinTriggerCenter;
import emaki.jiuwu.craft.corelib.api.action.descriptor.CoreActionStageDescriptor;
import emaki.jiuwu.craft.corelib.api.action.descriptor.CoreActionTriggerDescriptor;
import emaki.jiuwu.craft.corelib.api.action.execution.CoreActionExecutionContext;
import emaki.jiuwu.craft.corelib.api.action.execution.CoreActionExecutionResult;
import emaki.jiuwu.craft.corelib.api.action.execution.CoreActionExecutionStatus;
import emaki.jiuwu.craft.corelib.api.action.pipeline.compile.PhaseContract;
import emaki.jiuwu.craft.corelib.api.action.pipeline.compile.TriggerContract;
import emaki.jiuwu.craft.corelib.api.animation.AnimationDefinition;
import emaki.jiuwu.craft.corelib.api.animation.AnimationListener;
import emaki.jiuwu.craft.corelib.api.animation.AnimationPlaybackHandle;
import emaki.jiuwu.craft.corelib.api.animation.AnimationRegistration;
import emaki.jiuwu.craft.corelib.api.capability.ApiCapability;
import emaki.jiuwu.craft.corelib.api.capability.CapabilityRegistration;
import emaki.jiuwu.craft.corelib.api.contract.ApiStatus;
import emaki.jiuwu.craft.corelib.api.contract.EmakiResult;
import emaki.jiuwu.craft.corelib.api.contract.FailureKind;
import emaki.jiuwu.craft.corelib.api.contract.Unit;
import emaki.jiuwu.craft.corelib.api.dialog.CoreLibDialogs;
import emaki.jiuwu.craft.corelib.api.item.ConfiguredItemDefinition;
import emaki.jiuwu.craft.corelib.api.item.ItemBuildResult;
import emaki.jiuwu.craft.corelib.api.item.ItemComponentCapability;
import emaki.jiuwu.craft.corelib.api.readiness.ModuleReadinessListener;
import emaki.jiuwu.craft.corelib.api.readiness.ReadinessRegistration;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.command.CommandMapGuard;
import emaki.jiuwu.craft.corelib.api.world.WorldMountSupport;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceRef;
import emaki.jiuwu.craft.corelib.item.ConfiguredItemService;
import emaki.jiuwu.craft.corelib.library.NmsBridge;
import emaki.jiuwu.craft.corelib.item.ItemSourceUtil;
import emaki.jiuwu.craft.corelib.api.item.ItemTextBridge;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.log.LogTags;
import emaki.jiuwu.craft.corelib.log.LogTag;
import java.util.logging.Level;

public final class DefaultEmakiCoreLibApi implements EmakiCoreLibApi.Bridge {

    private static final CoreLibDialogs UNAVAILABLE_DIALOGS = new UnavailableDialogs();

    private final EmakiCoreLibPlugin plugin;
    private final ActionExecutionApiService actionExecution;
    private final ActionDescriptorApiService actionDescriptors;
    private volatile CoreLibDialogs dialogBridge;
    private volatile EmakiScheduling schedulingBridge;

    public DefaultEmakiCoreLibApi(EmakiCoreLibPlugin plugin) {
        this.plugin = plugin;
        actionExecution = new ActionExecutionApiService(plugin);
        actionDescriptors = new ActionDescriptorApiService(plugin);
    }

    @Override
    public <T> T requireService(Class<T> type) {
        return plugin.requireService(type);
    }

    @Override
    public WorldMountSupport worldMountSupport() {
        return NmsBridge.worldMountSupport(plugin.getDataFolder().toPath());
    }

    @Override
    public CommandMapGuard commandMapGuard() {
        return NmsBridge.commandMapGuard(plugin.getDataFolder().toPath());
    }

    @Override
    public ApiStatus status() {
        if (!plugin.isEnabled()) {
            return ApiStatus.notInstalled();
        }
        String pluginName = plugin.getName();
        String version = plugin.getPluginMeta().getVersion();

        return plugin.contentReady()
                ? ApiStatus.ready(pluginName, version, version)
                : ApiStatus.loading(pluginName, version, version);
    }

    @Override
    public CoreLibDialogs dialogs() {
        CoreLibDialogs resolved = dialogBridge;
        return resolved == null ? UNAVAILABLE_DIALOGS : resolved;
    }

    @Override
    public EmakiScheduling scheduling() {
        EmakiScheduling resolved = schedulingBridge;
        if (resolved == null) {
            resolved = new DefaultEmakiScheduling(plugin.executionDispatcher(), plugin.threadOwnership());
            schedulingBridge = resolved;
        }
        return resolved;
    }

    public void installDialogs(CoreLibDialogs dialogs) {
        this.dialogBridge = dialogs;
    }

    @Override
    public EmakiResult<String> itemDisplayName(String itemSource) {
        ItemSourceRef source = ItemSourceUtil.parse(itemSource);
        String displayName = plugin.itemSourceService().displayName(source);
        if (!Texts.isBlank(displayName)) {
            return EmakiResult.success(displayName);
        }
        String echoed = Texts.toStringSafe(itemSource);
        return echoed.isEmpty()
                ? EmakiResult.invalidInput("corelib.item.source_missing")
                : EmakiResult.partial(echoed, "corelib.item.display_name_unresolved");
    }

    @Override
    public EmakiResult<String> itemDisplayName(ItemStack itemStack) {
        if (itemStack == null || itemStack.getType().isAir()) {
            return EmakiResult.invalidInput("corelib.item.stack_missing");
        }
        ItemSourceRef source = plugin.itemSourceService().identifyItem(itemStack);
        String displayName = plugin.itemSourceService().displayName(source);
        if (!Texts.isBlank(displayName)) {
            return EmakiResult.success(displayName);
        }
        String effective = ItemTextBridge.effectiveNameText(itemStack);
        return Texts.isBlank(effective)
                ? EmakiResult.notFound("corelib.item.display_name_unresolved")
                : EmakiResult.partial(effective, "corelib.item.display_name_unresolved");
    }

    @Override
    public ItemBuildResult createConfiguredItem(ConfiguredItemDefinition definition, Map<String, ?> replacements) {
        ConfiguredItemService service = plugin.configuredItemService();
        return service == null
                ? ItemBuildResult.unavailable("CoreLib 配置物品服务不可用")
                : service.create(definition, replacements);
    }

    @Override
    public ItemBuildResult applyConfiguredItem(ItemStack itemStack,
            ConfiguredItemDefinition definition,
            Map<String, ?> replacements) {
        ConfiguredItemService service = plugin.configuredItemService();
        return service == null
                ? ItemBuildResult.unavailable("CoreLib 配置物品服务不可用")
                : service.apply(itemStack, definition, replacements);
    }

    @Override
    public List<ItemComponentCapability> itemComponentCapabilities() {
        ConfiguredItemService service = plugin.configuredItemService();
        return service == null ? List.of() : service.capabilities();
    }

    @Override
    public CompletableFuture<CoreActionExecutionResult> executeActionLineAsync(Plugin owner,
            String line,
            CoreActionExecutionContext context) {
        return actionExecution.execute(owner, line, context);
    }

    @Override
    public List<CoreActionStageDescriptor> actionStages() {
        return actionDescriptors.stages();
    }

    @Override
    public Optional<CoreActionStageDescriptor> actionStage(String stageId) {
        return actionDescriptors.stage(stageId);
    }

    @Override
    public List<CoreActionTriggerDescriptor> actionTriggers() {
        return actionDescriptors.triggers();
    }

    @Override
    public Optional<CoreActionTriggerDescriptor> actionTrigger(String triggerId) {
        return actionDescriptors.trigger(triggerId);
    }

    @Override
    public CoreStageRegistration registerActionStage(Plugin owner, CoreActionStage stage) {
        StageRegistry registry = plugin.stageRegistry();
        return registry == null
                ? CoreStageRegistration.unavailable(CoreStageKind.ACTION, "action.register.registry_unavailable")
                : registry.registerAction(owner, stage);
    }

    @Override
    public CoreStageRegistration registerActionSource(Plugin owner, CoreActionSource source) {
        StageRegistry registry = plugin.stageRegistry();
        return registry == null
                ? CoreStageRegistration.unavailable(CoreStageKind.SOURCE, "action.register.registry_unavailable")
                : registry.registerSource(owner, source);
    }

    @Override
    public CoreStageRegistration registerActionGate(Plugin owner, CoreActionGate gate) {
        StageRegistry registry = plugin.stageRegistry();
        return registry == null
                ? CoreStageRegistration.unavailable(CoreStageKind.GATE, "action.register.registry_unavailable")
                : registry.registerGate(owner, gate);
    }

    @Override
    public CoreTriggerRegistration registerActionTrigger(Plugin owner, CoreActionTrigger trigger) {
        if (owner != null && owner != plugin
                && trigger != null && trigger.id() != null
                && trigger.id().trim().toLowerCase(Locale.ROOT).startsWith(CoreTriggerKind.NAMESPACE + ":")) {
            return CoreTriggerRegistration.unavailable("action.trigger.register.reserved_namespace");
        }
        return plugin.triggerRegistry().register(owner, trigger);
    }

    @Override
    public CoreTriggerSubscription subscribeTrigger(Plugin owner, String triggerId,
            boolean cancelable, CoreTriggerHandler handler) {
        BuiltinTriggerCenter center = plugin.builtinTriggerCenter();
        if (center == null) {
            return CoreTriggerSubscription.unavailable("corelib_unavailable");
        }
        if (CoreTriggerKind.byId(triggerId) != null) {
            return center.subscribe(owner, triggerId, cancelable, handler);
        }
        if (triggerId != null && triggerId.indexOf(':') > 0
                && plugin.triggerRegistry().lookup(triggerId) != null) {
            return center.subscribeAction(owner, triggerId, handler);
        }
        return CoreTriggerSubscription.unavailable("corelib.trigger.subscribe.unknown_trigger");
    }

    @Override
    public CoreCronSubscription subscribeCron(Plugin owner, String triggerId, String expression,
            int maxExecutions, CoreTriggerHandler handler) {
        BuiltinTriggerCenter center = plugin.builtinTriggerCenter();
        return center == null
                ? CoreCronSubscription.unavailable("corelib_unavailable")
                : center.subscribeCron(owner, triggerId, expression, maxExecutions, handler);
    }

    @Override
    public boolean builtinTriggerEnabled(String triggerId) {
        BuiltinTriggerCenter center = plugin.builtinTriggerCenter();
        return center == null || center.triggerEnabled(triggerId);
    }

    @Override
    public CoreDeathContextRegistration registerDeathContext(Plugin owner,
            CoreDeathContextProvider provider) {
        BuiltinTriggerCenter center = plugin.builtinTriggerCenter();
        return center == null
                ? CoreDeathContextRegistration.unavailable("corelib_unavailable")
                : center.registerDeathContext(owner, provider);
    }

    @Override
    public CoreTargetRegistration registerTargetCondition(Plugin owner, CoreTargetCondition condition) {
        return plugin.targetConditionRegistry().register(owner, condition);
    }

    @Override
    public CoreConditionRegistration registerCondition(Plugin owner, CoreCondition condition) {
        return plugin.conditionTypeRegistry().register(owner, condition);
    }

    @Override
    public CoreDiagnosticRegistration registerDiagnosticMessages(Plugin owner, CoreDiagnosticMessages messages) {
        return DiagnosticMessageRegistry.shared().register(owner, messages);
    }

    @Override
    public CoreTargetRegistration registerTargetIdentityProvider(Plugin owner, CoreTargetIdentityProvider provider) {
        return plugin.targetIdentityRegistry().register(owner, provider);
    }

    @Override
    public CompletableFuture<EmakiResult<Unit>> dispatchTriggerAsync(Plugin owner,
            String triggerId,
            CoreTriggerDispatch dispatch) {
        if (owner == null) {
            return CompletableFuture.completedFuture(
                    EmakiResult.invalidInput("action.trigger.dispatch.no_owner"));
        }
        if (Texts.isBlank(triggerId)) {
            return CompletableFuture.completedFuture(
                    EmakiResult.invalidInput("action.trigger.dispatch.blank_id"));
        }
        if (dispatch == null) {
            return CompletableFuture.completedFuture(
                    EmakiResult.invalidInput("action.trigger.dispatch.no_dispatch"));
        }

        RegisteredTrigger registered = plugin.triggerRegistry().lookup(triggerId);
        if (registered == null) {
            return CompletableFuture.completedFuture(
                    EmakiResult.notFound("action.trigger.dispatch.unknown_trigger"));
        }
        if (registered.owner() != owner) {
            return CompletableFuture.completedFuture(
                    EmakiResult.failure(FailureKind.REJECTED, "action.trigger.dispatch.owner_mismatch"));
        }
        BuiltinTriggerCenter center = plugin.builtinTriggerCenter();
        if (center != null) {
            center.fireAction(registered.id(), new CoreTriggerHandler.CoreTriggerContext(
                    registered.id(), dispatch.casterId(), null, dispatch.variables(), dispatch.scope()));
        }
        if (dispatch.lines().isEmpty()) {
            return CompletableFuture.completedFuture(EmakiResult.ok());
        }

        CompletableFuture<Player> caster = dispatch.casterId() == null
                ? CompletableFuture.completedFuture(null)
                : plugin.executionDispatcher().submitGlobal(owner, () -> Bukkit.getPlayer(dispatch.casterId()));
        TriggerContract contract = registered.contract();
        return caster.thenCompose(player -> {
            CoreActionExecutionContext.Builder contextBuilder = CoreActionExecutionContext.builder()
                    .caster(player == null ? null : CoreActionSubject.of(player))
                    .phase(dispatch.phase())
                    .silent(dispatch.silent())
                    .variables(dispatch.variables());
            if (dispatch.hasTriggerName()) {
                contextBuilder.data(CoreActionKeys.TRIGGER, dispatch.triggerName());
            }
            return executeTriggerLines(owner, dispatch.lines(), contextBuilder.build(),
                    contract.phase(dispatch.phase()), 0, false, null);
        }).thenApply(DefaultEmakiCoreLibApi::triggerResult)
                .exceptionally(throwable -> EmakiResult.failure(FailureKind.INTERNAL_ERROR,
                        "action.trigger.dispatch.exception",
                        Map.of("error", Texts.toStringSafe(AsyncFailures.unwrap(throwable).getMessage()))));
    }

    @Override
    public boolean onStageRegistryRebuilt(Plugin owner, Runnable reregister) {
        return plugin.stageRebuildListeners().register(owner, reregister);
    }

    @Override
    public CoreStageRebuildRegistration addStageRegistryRebuildListener(Plugin owner, Runnable reregister) {
        return plugin.stageRebuildListeners().add(owner, reregister);
    }

    @Override
    public CapabilityRegistration publishCapabilities(Plugin owner, Set<ApiCapability> capabilities) {
        return plugin.capabilityRegistry().publish(owner, capabilities);
    }

    @Override
    public int revokeCapabilities(Plugin owner) {
        return plugin.capabilityRegistry().revokeAll(owner);
    }

    @Override
    public boolean hasCapability(ApiCapability capability) {
        return plugin.capabilityRegistry().has(capability);
    }

    @Override
    public Set<ApiCapability> capabilities() {
        return plugin.capabilityRegistry().all();
    }

    @Override
    public Set<ApiCapability> capabilitiesOf(String pluginName) {
        return plugin.capabilityRegistry().ownedBy(pluginName);
    }

    @Override
    public ReadinessRegistration whenReady(Plugin owner, String moduleName, Runnable callback) {
        return plugin.moduleReadinessRegistry().whenReady(owner, moduleName, callback,
                failure -> LogTags.send(plugin, LogTag.STARTUP, Level.WARNING, "startup.readiness_callback_failed", Map.of("plugin", failure.owner(), "module", failure.moduleName(), "error", failure.error())));
    }

    @Override
    public boolean isModuleReady(String moduleName) {
        return plugin.moduleReadinessRegistry().isReady(moduleName);
    }

    @Override
    public ReadinessRegistration addModuleListener(Plugin owner,
            String moduleName,
            ModuleReadinessListener listener) {
        return plugin.moduleReadinessRegistry().addListener(owner, moduleName, listener);
    }

    @Override
    public AnimationRegistration registerAnimation(Plugin owner, AnimationDefinition definition) {
        if (owner == null || definition == null || !definition.valid()) {
            return AnimationRegistration.unavailable("animation.definition_invalid");
        }
        plugin.animationRegistry().register(owner, definition);
        return new LiveAnimationRegistration(definition.id(),
                () -> plugin.animationRegistry().revoke(owner, definition.id()));
    }

    @Override
    public CompletableFuture<EmakiResult<AnimationPlaybackHandle>> playAnimationAsync(Plugin owner,
            Entity entity,
            String definitionId,
            CoreActionExecutionContext context) {
        return plugin.animationPlaybackService().play(owner, entity, definitionId, context);
    }

    @Override
    public boolean stopAnimation(Plugin owner, Entity entity, String definitionId) {
        return plugin.animationPlaybackService().stop(owner, entity, definitionId);
    }

    @Override
    public AnimationRegistration addAnimationListener(Plugin owner, AnimationListener listener) {
        if (owner == null || listener == null) {
            return AnimationRegistration.unavailable("animation.listener_invalid");
        }
        plugin.animationRegistry().addListener(owner, listener);
        return new LiveAnimationRegistration("", () -> plugin.animationRegistry().removeListener(owner));
    }

    private static final class LiveAnimationRegistration implements AnimationRegistration {

        private final String definitionId;
        private final Runnable revoke;
        private volatile boolean active = true;

        private LiveAnimationRegistration(String definitionId, Runnable revoke) {
            this.definitionId = definitionId;
            this.revoke = revoke;
        }

        @Override
        public boolean successful() {
            return true;
        }

        @Override
        public String definitionId() {
            return definitionId;
        }

        @Override
        public String reasonKey() {
            return "";
        }

        @Override
        public boolean active() {
            return active;
        }

        @Override
        public void close() {
            if (active) {
                active = false;
                revoke.run();
            }
        }
    }

    private CompletableFuture<TriggerExecution> executeTriggerLines(Plugin owner,
            List<String> lines,
            CoreActionExecutionContext context,
            PhaseContract phase,
            int index,
            boolean partial,
            CoreActionExecutionResult firstFailure) {
        if (index >= lines.size()) {
            return CompletableFuture.completedFuture(new TriggerExecution(partial, firstFailure));
        }
        String line = lines.get(index);
        if (Texts.isBlank(line)) {
            return executeTriggerLines(owner, lines, context, phase, index + 1, partial, firstFailure);
        }
        return actionExecution.execute(owner, line, context, phase).thenCompose(result -> {
            boolean nextPartial = partial || result.status() == CoreActionExecutionStatus.PARTIAL;
            CoreActionExecutionResult nextFailure = firstFailure == null && triggerFailed(result)
                    ? result
                    : firstFailure;
            return executeTriggerLines(owner, lines, context, phase, index + 1, nextPartial, nextFailure);
        });
    }

    private static boolean triggerFailed(CoreActionExecutionResult result) {
        return switch (result.status()) {
            case COMPILE_FAILED, EXECUTION_FAILED, INVALID_REQUEST, UNAVAILABLE -> true;
            case SUCCESS, SKIPPED, PARTIAL -> false;
        };
    }

    private static EmakiResult<Unit> triggerResult(TriggerExecution execution) {
        CoreActionExecutionResult failure = execution.failure();
        if (failure == null) {
            return execution.partial()
                    ? EmakiResult.partial(Unit.INSTANCE, "action.trigger.dispatch.partial")
                    : EmakiResult.ok();
        }
        FailureKind kind = switch (failure.status()) {
            case UNAVAILABLE -> FailureKind.UNAVAILABLE;
            case INVALID_REQUEST, COMPILE_FAILED -> FailureKind.INVALID_INPUT;
            case EXECUTION_FAILED -> failureKind(failure.failureKind());
            case SUCCESS, SKIPPED, PARTIAL -> FailureKind.INTERNAL_ERROR;
        };
        String reasonKey = Texts.isBlank(failure.reasonKey())
                ? "action.trigger.dispatch.line_failed"
                : failure.reasonKey();
        return EmakiResult.failure(kind, reasonKey, failure.reasonArguments());
    }

    private static FailureKind failureKind(CoreActionFailureKind kind) {
        if (kind == null) {
            return FailureKind.INTERNAL_ERROR;
        }
        return switch (kind) {
            case INVALID_CONFIG -> FailureKind.INVALID_INPUT;
            case MISSING_CONTEXT, REJECTED -> FailureKind.REJECTED;
            case WRONG_THREAD -> FailureKind.WRONG_THREAD;
            case OWNER_DISABLED -> FailureKind.UNAVAILABLE;
            case TIMEOUT, INTERNAL_ERROR -> FailureKind.INTERNAL_ERROR;
        };
    }

    private record TriggerExecution(boolean partial, CoreActionExecutionResult failure) {
    }

}
