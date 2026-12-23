package emaki.jiuwu.craft.corelib.api;

import emaki.jiuwu.craft.corelib.api.contract.BridgeState;
import java.util.List;
import emaki.jiuwu.craft.corelib.api.editor.YamlTextDocument;
import emaki.jiuwu.craft.corelib.api.editor.EditorFieldSpec;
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
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import emaki.jiuwu.craft.corelib.api.action.CoreActionGate;
import emaki.jiuwu.craft.corelib.api.action.CoreActionSource;
import emaki.jiuwu.craft.corelib.api.action.CoreActionStage;
import emaki.jiuwu.craft.corelib.api.action.CoreActionTrigger;
import emaki.jiuwu.craft.corelib.api.action.CoreStageKind;
import emaki.jiuwu.craft.corelib.api.action.CoreStageRebuildRegistration;
import emaki.jiuwu.craft.corelib.api.action.CoreStageRegistration;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetCondition;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetIdentityProvider;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetRegistration;
import emaki.jiuwu.craft.corelib.api.condition.CoreCondition;
import emaki.jiuwu.craft.corelib.api.condition.CoreConditionRegistration;
import emaki.jiuwu.craft.corelib.api.action.CoreTriggerDispatch;
import emaki.jiuwu.craft.corelib.api.action.CoreTriggerRegistration;
import emaki.jiuwu.craft.corelib.api.action.descriptor.CoreActionStageDescriptor;
import emaki.jiuwu.craft.corelib.api.action.descriptor.CoreActionTriggerDescriptor;
import emaki.jiuwu.craft.corelib.api.action.execution.CoreActionExecutionContext;
import emaki.jiuwu.craft.corelib.api.action.execution.CoreActionExecutionResult;
import emaki.jiuwu.craft.corelib.api.animation.AnimationDefinition;
import emaki.jiuwu.craft.corelib.api.animation.AnimationListener;
import emaki.jiuwu.craft.corelib.api.animation.AnimationPlaybackHandle;
import emaki.jiuwu.craft.corelib.api.animation.AnimationRegistration;
import emaki.jiuwu.craft.corelib.api.cache.CacheManager;
import emaki.jiuwu.craft.corelib.api.capability.ApiCapability;
import emaki.jiuwu.craft.corelib.api.capability.CapabilityRegistration;
import emaki.jiuwu.craft.corelib.api.command.CommandMapGuard;
import emaki.jiuwu.craft.corelib.api.contract.EmakiResult;
import emaki.jiuwu.craft.corelib.api.contract.Unit;
import emaki.jiuwu.craft.corelib.api.diagnostics.CoreDiagnosticMessages;
import emaki.jiuwu.craft.corelib.api.diagnostics.CoreDiagnosticRegistration;
import emaki.jiuwu.craft.corelib.api.dialog.CoreLibDialogs;
import emaki.jiuwu.craft.corelib.api.item.ConfiguredItemDefinition;
import emaki.jiuwu.craft.corelib.api.item.ConfiguredItemAccess;
import emaki.jiuwu.craft.corelib.api.item.ItemBuildResult;
import emaki.jiuwu.craft.corelib.api.item.ItemComponentCapability;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceAccess;
import emaki.jiuwu.craft.corelib.api.furniture.FurnitureEventAccess;
import emaki.jiuwu.craft.corelib.api.placeholder.AbstractEmakiPlaceholderExpansion;
import emaki.jiuwu.craft.corelib.api.expression.ExpressionAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.bootstrap.BootstrapAccess;
import emaki.jiuwu.craft.corelib.api.economy.EconomyManager;
import emaki.jiuwu.craft.corelib.api.bootstrap.BootstrapHooks;
import java.util.function.BiFunction;
import java.util.function.Function;
import emaki.jiuwu.craft.corelib.api.async.AsyncFileAccess;
import emaki.jiuwu.craft.corelib.api.yaml.AsyncYamlAccess;
import emaki.jiuwu.craft.corelib.api.assembly.NamespaceRegistry;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.metrics.MetricsRegistration;
import emaki.jiuwu.craft.corelib.api.readiness.ModuleReadinessListener;
import emaki.jiuwu.craft.corelib.api.readiness.ModuleReadinessPhase;
import emaki.jiuwu.craft.corelib.api.readiness.ReadinessRegistration;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.display.TextDisplayService;
import emaki.jiuwu.craft.corelib.api.display.ItemDisplayService;
import emaki.jiuwu.craft.corelib.api.display.DisplayRuntimeSettings;
import emaki.jiuwu.craft.corelib.api.trigger.CoreCronSubscription;
import emaki.jiuwu.craft.corelib.api.trigger.CoreDeathContextProvider;
import emaki.jiuwu.craft.corelib.api.trigger.CoreDeathContextRegistration;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerCategory;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerHandler;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerKind;
import emaki.jiuwu.craft.corelib.api.trigger.CoreTriggerSubscription;
import emaki.jiuwu.craft.corelib.api.world.WorldMountSupport;

/** Public facade for the shared EmakiCoreLib runtime.
 * <p>Check {@link #status()} before relying on results. When CoreLib is absent, accessors return no-op views and operations return {@link EmakiResult#unavailable()} or their documented empty value. Depend on {@code emaki-corelib-api} as {@code provided} or {@code compileOnly}; do not shade it
 */
public final class EmakiCoreLibApi {

    static final String RUNTIME_PLUGIN_NAME = "EmakiCoreLib";

    static final BridgeState<Bridge> bridge = new BridgeState<>();

    private EmakiCoreLibApi() {
    }

    /** Installs the backing bridge; internal lifecycle use only */
    @ApiStatus.Internal
    public static void install(@NotNull Bridge bridge) { EmakiCoreLibApiDelegate.install(bridge); }

    /** Removes {@code bridge} only when it is still active; otherwise no-op */
    @ApiStatus.Internal
    public static void uninstall(@Nullable Bridge bridge) { EmakiCoreLibApiDelegate.uninstall(bridge); }

    /** Resolves a runtime service or the EmakiCoreLib plugin instance through the installed bridge.
     * <p>When no bridge is installed yet, for example during EmakiCoreLib's own enable sequence, resolution falls back to the Bukkit plugin manager so behaviour matches the former static lookup entry point
     * @param type the service or plugin type to resolve
     * @param <T>  the service type
     * @return the resolved instance, never {@code null}
     * @throws IllegalStateException when EmakiCoreLib is not loaded or the service is not registered
     */
    public static <T> T requireService(@NotNull Class<T> type) { return EmakiCoreLibApiDelegate.requireService(type); }

    /** Resolves an optional runtime service, returning {@code null} when it is unavailable. */
    public static <T> @Nullable T getService(@Nullable Class<T> type) { return EmakiCoreLibApiDelegate.getService(type); }

    /** Resolves the shared item source access contract through the installed CoreLib bridge. */
    public static @NotNull ItemSourceAccess itemSourceService() {
        return EmakiCoreLibApiDelegate.itemSourceService();
    }

    /** Resolves the shared configured item access contract through the installed CoreLib bridge. */
    public static @NotNull ConfiguredItemAccess configuredItemService() {
        return EmakiCoreLibApiDelegate.configuredItemService();
    }

    /** Resolves the normalized furniture event relay through the installed CoreLib bridge. */
    public static @NotNull FurnitureEventAccess furnitureEventRelay() {
        return EmakiCoreLibApiDelegate.furnitureEventRelay();
    }

    public static @NotNull AsyncYamlAccess asyncYamlFiles() {
        return EmakiCoreLibApiDelegate.asyncYamlFiles();
    }

    public static @NotNull AsyncYamlAccess asyncYamlFiles(@Nullable Plugin owner) {
        return EmakiCoreLibApiDelegate.asyncYamlFiles(owner);
    }

    public static @NotNull AsyncFileAccess.FileScope asyncFileScope(@Nullable Plugin owner) {
        return EmakiCoreLibApiDelegate.asyncFileScope(owner);
    }

    public static @NotNull MessageAccess createModuleMessageAccess(JavaPlugin plugin, LanguageAccess language, String defaultPrefix, boolean includePrefixInLogs) {
        return EmakiCoreLibApiDelegate.createModuleMessageAccess(plugin, language, defaultPrefix, includePrefixInLogs);
    }

    public static @NotNull MessageAccess createModuleMessageAccess(JavaPlugin plugin, LanguageAccess language, String defaultPrefix) {
        return createModuleMessageAccess(plugin, language, defaultPrefix, false);
    }

    public static @NotNull MessageAccess createModuleMessageAccess(JavaPlugin plugin, String defaultPrefix, Function<String, String> messageResolver, BiFunction<String, Map<String, ?>, String> replacementResolver, boolean includePrefixInLogs) {
        return EmakiCoreLibApiDelegate.createModuleMessageAccess(plugin, defaultPrefix, messageResolver, replacementResolver, includePrefixInLogs);
    }

    public static @NotNull DebugLoggerAccess createModuleDebugLogger(JavaPlugin plugin, LanguageAccess language) {
        return EmakiCoreLibApiDelegate.createModuleDebugLogger(plugin, language);
    }

    public static @NotNull BootstrapAccess createBootstrapService(JavaPlugin plugin, MessageAccess messages,
            List<String> versionedFiles, List<String> staticFiles, List<String> defaultDataFiles,
            List<String> extraDirectories, BootstrapHooks hooks) {
        return EmakiCoreLibApiDelegate.createBootstrapService(plugin, messages, versionedFiles, staticFiles,
                defaultDataFiles, extraDirectories, hooks);
    }

    public static @NotNull EconomyManager createEconomyManager(JavaPlugin plugin) {
        return EmakiCoreLibApiDelegate.createEconomyManager(plugin);
    }

    /** Resolves the shared namespace registry through the installed CoreLib bridge. */
    public static @NotNull NamespaceRegistry namespaceRegistry() {
        return EmakiCoreLibApiDelegate.namespaceRegistry();
    }

    /** Creates a module-scoped language access facade through the installed CoreLib bridge. */
    public static @NotNull LanguageAccess createModuleLanguageAccess(@NotNull JavaPlugin plugin) {
        return EmakiCoreLibApiDelegate.createModuleLanguageAccess(plugin);
    }

    /** Creates a bounded cache manager through the installed CoreLib bridge. */
    public static <K, V> @NotNull CacheManager<K, V> createCacheManager(int maxSize, long expireAfterAccessMillis) {
        return EmakiCoreLibApiDelegate.createCacheManager(maxSize, expireAfterAccessMillis);
    }

    /** Applies PlaceholderAPI placeholders when available; null when unavailable or on failure. */
    public static @Nullable String applyPlaceholderApi(@Nullable Player player, @NotNull String text) {
        return EmakiCoreLibApiDelegate.applyPlaceholderApi(player, text);
    }

    /** Returns the current CoreLib config model, or null when unavailable. */
    public static @Nullable CoreLibConfig configModel() {
        return EmakiCoreLibApiDelegate.configModel();
    }

    /** Returns the owning core plugin instance, or null when unavailable. */
    public static @Nullable Plugin ownerPlugin() {
        return EmakiCoreLibApiDelegate.ownerPlugin();
    }

    public static @NotNull TextDisplayService createTextDisplayService(@NotNull Plugin owner, @Nullable String backendName,
            @Nullable DisplayRuntimeSettings settings, @NotNull EmakiScheduling dispatcher) {
        return EmakiCoreLibApiDelegate.createTextDisplayService(owner, backendName, settings, dispatcher);
    }

    public static @NotNull ItemDisplayService createItemDisplayService(@NotNull Plugin owner, @Nullable String backendName,
            @Nullable DisplayRuntimeSettings settings, @NotNull EmakiScheduling dispatcher) {
        return EmakiCoreLibApiDelegate.createItemDisplayService(owner, backendName, settings, dispatcher);
    }

    public static @NotNull List<EditorFieldSpec> structuralEditorSpecs(@Nullable YamlTextDocument draft,
            @Nullable String[] base, @Nullable List<EditorFieldSpec> curated) {
        return EmakiCoreLibApiDelegate.structuralEditorSpecs(draft, base, curated);
    }

    public static @NotNull String describeEditorValue(@Nullable Object value) {
        return EmakiCoreLibApiDelegate.describeEditorValue(value);
    }
    public static @NotNull emaki.jiuwu.craft.corelib.api.editor.EditorHost createEditorService(org.bukkit.plugin.java.JavaPlugin plugin, emaki.jiuwu.craft.corelib.api.gui.GuiService gui, emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader templates, emaki.jiuwu.craft.corelib.api.text.MessageAccess messages, emaki.jiuwu.craft.corelib.api.chat.ChatInputService chatInput, emaki.jiuwu.craft.corelib.api.editor.EditorModule module) {
        return EmakiCoreLibApiDelegate.createEditorService(plugin, gui, templates, messages, chatInput, module);
    }
    public static boolean isScriptEngineAvailable() {
        return EmakiCoreLibApiDelegate.isScriptEngineAvailable();
    }

    public static @NotNull emaki.jiuwu.craft.corelib.api.script.host.ScriptHost createScriptHost(@Nullable org.bukkit.plugin.Plugin owner, @NotNull java.nio.file.Path scriptsDirectory, @NotNull emaki.jiuwu.craft.corelib.api.script.host.ScriptHostSettings settings, @NotNull java.util.Map<String, Object> bindings) {
        return EmakiCoreLibApiDelegate.createScriptHost(owner, scriptsDirectory, settings, bindings);
    }

    /** Renders PlaceholderAPI placeholders with the same semantics as corelib PlaceholderRenderer.renderPapi. */
    public static String renderPapi(Player player, String text, DebugLoggerAccess debugLogger, String source) {
        return EmakiCoreLibApiDelegate.renderPapi(player, text, debugLogger, source);
    }

    /** Applies PlaceholderAPI placeholders (throws when the API or call fails, matching PlaceholderAPI.setPlaceholders). */
    public static String setPlaceholders(@Nullable Player player, @NotNull String text) {
        return EmakiCoreLibApiDelegate.setPlaceholders(player, text);
    }

    /** Expression evaluation backend exposed through the installed CoreLib bridge. */
    public static ExpressionAccess expressionAccess() {
        return EmakiCoreLibApiDelegate.expressionAccess();
    }

    /** Registers a placeholder expansion through the installed CoreLib bridge. */
    public static boolean registerPlaceholderExpansion(@NotNull AbstractEmakiPlaceholderExpansion expansion) {
        return EmakiCoreLibApiDelegate.registerPlaceholderExpansion(expansion);
    }

    /** Unregisters a placeholder expansion through the installed CoreLib bridge. */
    public static void unregisterPlaceholderExpansion(@NotNull AbstractEmakiPlaceholderExpansion expansion) {
        EmakiCoreLibApiDelegate.unregisterPlaceholderExpansion(expansion);
    }

    /**
     * {@return availability and identity metadata; never {@code null}, and
     * {@link emaki.jiuwu.craft.corelib.api.contract.ApiStatus#notInstalled()} when no bridge is installed}
     */
    public static @NotNull emaki.jiuwu.craft.corelib.api.contract.ApiStatus status() { return EmakiCoreLibApiDelegate.status(); }

    /**
     * {@return the vanilla dialog layer; never {@code null}, and a no-op implementation when EmakiCoreLib is unavailable}
     */
    public static @NotNull CoreLibDialogs dialogs() { return EmakiCoreLibApiDelegate.dialogs(); }

    /**
     * {@return the Folia-safe scheduling view; never {@code null}, and a no-op implementation whose tokens are already cancelled when EmakiCoreLib is unavailable}
     */
    public static @NotNull EmakiScheduling scheduling() { return EmakiCoreLibApiDelegate.scheduling(); }

    /** Registers optional bStats metrics and returns a no-op handle when CoreLib is unavailable. */
    public static @NotNull MetricsRegistration registerMetrics(@Nullable JavaPlugin plugin, int pluginId) {
        return EmakiCoreLibApiDelegate.registerMetrics(plugin, pluginId);
    }

    /** Resolves the shared world mount support used to create and unload worlds on Folia, where the vanilla world creation API is a stub.
     * <p>The implementation lives in the EmakiNms runtime library that EmakiCoreLib downloads and loads itself; it is created on first use and shared by every caller. On non-Folia servers the implementation delegates to the plain Bukkit world API.</p>
     * <p><strong>Thread:</strong> any thread</p>
     * @return the shared support instance, or {@code null} when EmakiCoreLib is unavailable
     * @throws IllegalStateException when the runtime library cannot be loaded
     */
    public static @Nullable WorldMountSupport worldMountSupport() { return EmakiCoreLibApiDelegate.worldMountSupport(); }

    /** Resolves the command map guard used to intercept plugin-issued command dispatches on behalf of players.
     * <p>The implementation lives in the EmakiNms runtime library that EmakiCoreLib downloads and loads itself; it is created on first use and shared by every caller.</p>
     * <p><strong>Thread:</strong> any thread</p>
     * @return the shared guard instance, or {@code null} when EmakiCoreLib is unavailable
     * @throws IllegalStateException when the runtime library cannot be loaded
     */
    public static @Nullable CommandMapGuard commandMapGuard() { return EmakiCoreLibApiDelegate.commandMapGuard(); }

    /** Resolves a unified display name for an item source shorthand or identifier.
     * <p>The returned value is MiniMessage text and may contain translatable components so the client renders vanilla names in its active language. When no resolver produces a name, the given identifier is echoed back as a {@code Partial} result so callers still have renderable text while knowing resolution did not really happen.
     * <p><strong>Thread:</strong> any thread
     * @param itemSource item source shorthand such as {@code minecraft-apple} or
     * {@code craftengine-namespace:id}
     * @return the resolved display name
     */
    public static @NotNull EmakiResult<String> itemDisplayName(@Nullable String itemSource) { return EmakiCoreLibApiDelegate.itemDisplayName(itemSource); }

    /** Resolves a unified display name for a real item stack.
     * <p><strong>Thread:</strong> any thread, but the stack must not be mutated concurrently
     * @param itemStack item stack to inspect
     * @return the resolved display name
     */
    public static @NotNull EmakiResult<String> itemDisplayName(@Nullable ItemStack itemStack) { return EmakiCoreLibApiDelegate.itemDisplayName(itemStack); }

    /** Creates an item from a version-independent configured definition.
     * <p>This method deliberately does not return
     * {@link EmakiResult}. {@link ItemBuildResult} is already a complete result model: it separates
     * {@link ItemBuildResult#success()} from {@link ItemBuildResult#issues()} and reports unavailability as an error issue. Wrapping it would hide the component-level diagnostics that callers need exactly when the build failed.
     * <p><strong>Thread:</strong> any thread
     * @param definition the configured definition
     * @return the build outcome with diagnostics; never {@code null}
     */
    public static @NotNull ItemBuildResult createConfiguredItem(@Nullable ConfiguredItemDefinition definition) { return EmakiCoreLibApiDelegate.createConfiguredItem(definition); }

    /** Creates an item after recursively replacing string values in the definition.
     * <p><strong>Thread:</strong> any thread
     * @param definition   the configured definition
     * @param replacements placeholder substitutions applied to every string value
     * @return the build outcome with diagnostics; never {@code null}
     */
    public static @NotNull ItemBuildResult createConfiguredItem(@Nullable ConfiguredItemDefinition definition,
            @Nullable Map<String, ?> replacements) { return EmakiCoreLibApiDelegate.createConfiguredItem(definition, replacements); }

    /** Applies a configured definition as a patch to an existing item stack.
     * <p><strong>Thread:</strong> any thread
     * @param itemStack  the stack to patch
     * @param definition the configured definition to apply
     * @return the patch outcome with diagnostics; never {@code null}
     */
    public static @NotNull ItemBuildResult applyConfiguredItem(@Nullable ItemStack itemStack,
            @Nullable ConfiguredItemDefinition definition) { return EmakiCoreLibApiDelegate.applyConfiguredItem(itemStack, definition); }

    /** Applies a configured definition after recursively replacing its string values.
     * <p><strong>Thread:</strong> any thread
     * @param itemStack    the stack to patch
     * @param definition   the configured definition to apply
     * @param replacements placeholder substitutions applied to every string value
     * @return the patch outcome with diagnostics; never {@code null}
     */
    public static @NotNull ItemBuildResult applyConfiguredItem(@Nullable ItemStack itemStack,
            @Nullable ConfiguredItemDefinition definition,
            @Nullable Map<String, ?> replacements) { return EmakiCoreLibApiDelegate.applyConfiguredItem(itemStack, definition, replacements); }

    /** {@return the current runtime and catalog item component capabilities; empty when unavailable} */
    public static @NotNull List<ItemComponentCapability> itemComponentCapabilities() { return EmakiCoreLibApiDelegate.itemComponentCapabilities(); }

    /** Looks up one component capability by id. The id is normalised with {@link Locale#ROOT} and given the {@code minecraft:} namespace when none is present
     * @param componentId the component id, with or without namespace
     * @return the capability when known, otherwise an empty optional
     */
    public static @NotNull Optional<ItemComponentCapability> itemComponentCapability(@Nullable String componentId) { return EmakiCoreLibApiDelegate.itemComponentCapability(componentId); }

    /** Compiles and executes one action pipeline line through EmakiCoreLib's shared action engine.
     * <p>The method may be called from any thread. It does not promise a fixed completion thread: the future may complete on the calling thread for immediate validation results, or on the final stage's execution domain. Schedule through {@link #scheduling()} before touching Bukkit state in a continuation.</p>
     * <p>Compilation and business failures complete normally as a structured result. The runtime parser, compiled representation and interpreter remain internal implementation details</p>
     * @param owner plugin that owns the execution lifecycle
     * @param line one complete action pipeline line
     * @param context immutable caster, target, origin and typed-data input; defaults when {@code null}
     * @return a future carrying compile diagnostics and the final execution outcome
     */
    public static @NotNull CompletableFuture<CoreActionExecutionResult> executeActionLineAsync(
            @Nullable Plugin owner,
            @Nullable String line,
            @Nullable CoreActionExecutionContext context) { return EmakiCoreLibApiDelegate.executeActionLineAsync(owner, line, context); }

    /** {@return immutable metadata for every currently registered action stage} */
    public static @NotNull List<CoreActionStageDescriptor> actionStages() { return EmakiCoreLibApiDelegate.actionStages(); }

    /** Looks up one registered stage by id
     * @param stageId stage id, matched case-insensitively
     * @return the immutable descriptor, or an empty optional
     */
    public static @NotNull Optional<CoreActionStageDescriptor> actionStage(@Nullable String stageId) { return EmakiCoreLibApiDelegate.actionStage(stageId); }

    /** {@return immutable metadata for every currently registered action trigger} */
    public static @NotNull List<CoreActionTriggerDescriptor> actionTriggers() { return EmakiCoreLibApiDelegate.actionTriggers(); }

    /** Looks up one registered trigger by id
     * @param triggerId namespaced trigger id, matched case-insensitively
     * @return the immutable descriptor, or an empty optional
     */
    public static @NotNull Optional<CoreActionTriggerDescriptor> actionTrigger(@Nullable String triggerId) { return EmakiCoreLibApiDelegate.actionTrigger(triggerId); }

    /** Registers an action stage into EmakiCoreLib's single stage registry.
     * <p>There is no {@code source} parameter and no unregister-by-id method: a stage is revoked only through the returned handle or by its owner being disabled, so one plugin can no longer retire another plugin's stage.</p>
     * <p>Keep the handle and close it in {@code onDisable}. Because a EmakiCoreLib reload rebuilds the stage table, also register a rebuild callback through {@link #onStageRegistryRebuilt} or the stage will be gone after the first reload</p>
     * @param owner plugin that owns the stage lifecycle
     * @param stage the stage implementation
     * @return a revocable handle; an inactive handle when EmakiCoreLib is unavailable
     */
    public static @NotNull CoreStageRegistration registerActionStage(@Nullable Plugin owner,
            @Nullable CoreActionStage stage) { return EmakiCoreLibApiDelegate.registerActionStage(owner, stage); }

    /** Registers a source stage, which produces the target flow a pipeline starts from
     * @param owner plugin that owns the stage lifecycle
     * @param source the source implementation
     * @return a revocable handle; an inactive handle when EmakiCoreLib is unavailable
     */
    public static @NotNull CoreStageRegistration registerActionSource(@Nullable Plugin owner,
            @Nullable CoreActionSource source) { return EmakiCoreLibApiDelegate.registerActionSource(owner, source); }

    /** Registers a gate stage, which narrows or transforms the target flow
     * @param owner plugin that owns the stage lifecycle
     * @param gate the gate implementation
     * @return a revocable handle; an inactive handle when EmakiCoreLib is unavailable
     */
    public static @NotNull CoreStageRegistration registerActionGate(@Nullable Plugin owner,
            @Nullable CoreActionGate gate) { return EmakiCoreLibApiDelegate.registerActionGate(owner, gate); }

    /** Registers a namespaced trigger contract; the owner still dispatches the business moment. Duplicate or unqualified ids fail. Close the handle on disable and re-register after reload via
     * {@link #onStageRegistryRebuilt}; the handle is inactive when CoreLib is unavailable
     */
    public static @NotNull CoreTriggerRegistration registerActionTrigger(@Nullable Plugin owner,
            @Nullable CoreActionTrigger trigger) { return EmakiCoreLibApiDelegate.registerActionTrigger(owner, trigger); }

    /** Dispatches a registered trigger after validating its declared phase contract. Unknown ids return
     * {@code NOT_FOUND}. Registered subscribers are notified synchronously with the dispatch variables
     * and scope; the declared pipeline lines (if any) then run through the action engine. The future may
     * complete on any stage's execution domain; schedule through {@link #scheduling()} before touching
     * Bukkit state in continuations
     */
    public static @NotNull CompletableFuture<EmakiResult<Unit>> dispatchTriggerAsync(
            @Nullable Plugin owner,
            @Nullable String triggerId,
            @Nullable CoreTriggerDispatch dispatch) { return EmakiCoreLibApiDelegate.dispatchTriggerAsync(owner, triggerId, dispatch); }

    /** Subscribes to one registered trigger. For a built-in trigger the first live subscription mounts
     * the trigger's Bukkit listener and the last one closing it unmounts the listener again.
     * <p>For a namespaced action trigger previously declared through
     * {@link #registerActionTrigger(Plugin, CoreActionTrigger)}, the handler is invoked when its owner
     * dispatches through {@link #dispatchTriggerAsync(Plugin, String, CoreTriggerDispatch)}; such triggers
     * carry no Bukkit event to cancel, so {@code cancelable} is ignored.</p>
     * <p>Declare {@code cancelable} only for {@link CoreTriggerCategory#ACTIVE} triggers that should
     * be able to cancel their original event; a cancelable subscription makes EmakiCoreLib wait for
     * the handler's future within the same tick before deciding. Close the handle on disable.</p>
     * @param owner plugin that owns the subscription lifecycle
     * @param triggerId bare built-in trigger id, or a namespaced action trigger id; matched case-insensitively
     * @param cancelable whether this subscriber may cancel the original event
     * @param handler callback invoked on each firing
     * @return a revocable handle; an inactive handle when EmakiCoreLib is unavailable or the id is not registered
     */
    public static @NotNull CoreTriggerSubscription subscribeTrigger(@Nullable Plugin owner,
            @Nullable String triggerId,
            boolean cancelable,
            @Nullable CoreTriggerHandler handler) { return EmakiCoreLibApiDelegate.subscribeTrigger(owner, triggerId, cancelable, handler); }

    /** Schedules an owner-scoped cron callback. The callback runs on the global scheduler and must
     * schedule through {@link #scheduling()} before touching Bukkit state.
     * @param owner plugin that owns the schedule lifecycle
     * @param triggerId trigger id reported to the handler, such as a per-skill cron id
     * @param expression cron expression
     * @param maxExecutions maximum number of runs, or {@code 0} for unlimited
     * @param handler callback invoked on each run
     * @return a revocable handle; an inactive handle when EmakiCoreLib is unavailable or the expression is invalid
     */
    public static @NotNull CoreCronSubscription subscribeCron(@Nullable Plugin owner,
            @Nullable String triggerId,
            @Nullable String expression,
            int maxExecutions,
            @Nullable CoreTriggerHandler handler) { return EmakiCoreLibApiDelegate.subscribeCron(owner, triggerId, expression, maxExecutions, handler); }

    /** Reports whether one built-in trigger is enabled by server-owner configuration
     * @param triggerId bare built-in trigger id, matched case-insensitively
     * @return whether the trigger is enabled; {@code true} when EmakiCoreLib is unavailable
     */
    public static boolean builtinTriggerEnabled(@Nullable String triggerId) { return EmakiCoreLibApiDelegate.builtinTriggerEnabled(triggerId); }

    /** {@return every built-in trigger kind, in declaration order} */
    public static @NotNull List<CoreTriggerKind> builtinTriggerKinds() { return List.of(CoreTriggerKind.values()); }

    /** Registers a contributor of extra variables for the built-in {@code death} trigger.
     * <p>The built-in death trigger knows only what Bukkit reports; a plugin owning a richer notion of where the
     * player died registers a provider so one firing carries its variables too. Called on the main thread inside the
     * death handler before subscribers run, so it must not block. One owner holds at most one provider: registering
     * again replaces the earlier one. Keep the handle and close it on disable</p>
     * @param owner plugin that owns the provider lifecycle
     * @param provider the contributor; returning an empty map leaves the base death variables unchanged
     * @return a revocable handle; an inactive handle when EmakiCoreLib is unavailable or the provider is {@code null}
     */
    public static @NotNull CoreDeathContextRegistration registerDeathContext(@Nullable Plugin owner,
            @Nullable CoreDeathContextProvider provider) { return EmakiCoreLibApiDelegate.registerDeathContext(owner, provider); }

    /** Registers a stage/trigger re-registration callback for reload. A second callback for the same owner replaces the first; owner disable removes it automatically.
     * <p>This compatibility method retains replacement semantics. Prefer
     * {@link #addStageRegistryRebuildListener} when one plugin has independent registrars</p>
     */
    public static boolean onStageRegistryRebuilt(@Nullable Plugin owner, @Nullable Runnable reregister) { return EmakiCoreLibApiDelegate.onStageRegistryRebuilt(owner, reregister); }

    /** Registers one independent stage/trigger re-registration callback for reload.
     * <p>Callbacks from the same owner do not replace each other. Keep and close the returned handle when the registrar is retired; owner disable also prevents future replay</p>
     * @param owner plugin that owns the callback lifecycle
     * @param reregister registration routine to replay after a registry rebuild
     * @return a revocable registration, inactive when CoreLib is unavailable or input is invalid
     */
    public static @NotNull CoreStageRebuildRegistration addStageRegistryRebuildListener(
            @Nullable Plugin owner,
            @Nullable Runnable reregister) { return EmakiCoreLibApiDelegate.addStageRegistryRebuildListener(owner, reregister); }

    /** Registers one typed target condition for use in {@code action.selectors} condition blocks.
     * <p>Node types resolve against CoreLib's built-ins first, so a plugin cannot shadow a built-in name; a duplicate id is rejected with a stable reason key naming the current owner. Keep the handle and close it on disable. Unlike the action stage table, this registry survives an EmakiCoreLib reload, so no rebuild callback is required</p>
     * @param owner     plugin that owns the condition lifecycle
     * @param condition the condition implementation
     * @return a revocable handle; an inactive handle when EmakiCoreLib is unavailable
     */
    public static @NotNull CoreTargetRegistration registerTargetCondition(@Nullable Plugin owner,
            @Nullable CoreTargetCondition condition) { return EmakiCoreLibApiDelegate.registerTargetCondition(owner, condition); }

    /** Registers one mob-system identity provider for the shared target selector.
     * <p>CoreLib answers {@code mythicmobs} itself; other systems, including the Emaki gameplay modules, publish their own provider here. The same lifecycle rules as
     * {@link #registerTargetCondition(Plugin, CoreTargetCondition)} apply: close the handle on disable, duplicate system ids are rejected, and the registration survives an EmakiCoreLib reload</p>
     * @param owner    plugin that owns the provider lifecycle
     * @param provider the identity provider
     * @return a revocable handle; an inactive handle when EmakiCoreLib is unavailable
     */
    public static @NotNull CoreTargetRegistration registerTargetIdentityProvider(@Nullable Plugin owner,
            @Nullable CoreTargetIdentityProvider provider) { return EmakiCoreLibApiDelegate.registerTargetIdentityProvider(owner, provider); }

    /** Registers one typed condition usable inside any {@code condition} block, including nested groups.
     * <p>This is the general condition counterpart of {@link #registerTargetCondition(Plugin, CoreTargetCondition)}: a node written as {@code type: <id>} resolves against the registered conditions after CoreLib's own expression and group nodes. The same lifecycle rules apply — close the handle on disable, duplicate ids are rejected, and the registration survives an EmakiCoreLib reload</p>
     * @param owner     plugin that owns the condition lifecycle
     * @param condition the condition implementation
     * @return a revocable handle; an inactive handle when EmakiCoreLib is unavailable
     */
    public static @NotNull CoreConditionRegistration registerCondition(@Nullable Plugin owner,
            @Nullable CoreCondition condition) { return EmakiCoreLibApiDelegate.registerCondition(owner, condition); }

    /** Registers one plugin's diagnostic message contribution.
     * <p>CoreLib renders reason keys produced by every plugin's action stages and sources; the owning plugin keeps those texts in its own lang resources and publishes resolution here. Resolution order is: the rendering plugin's own lang first, then every contribution in registration order, first non-blank wins. Close the handle on disable; owner disable also revokes it automatically, and the registration survives an EmakiCoreLib reload
     * @param owner    plugin that owns the diagnostic keys
     * @param messages resolver reading the owner's own lang resources
     * @return a revocable handle; an inactive handle when EmakiCoreLib is unavailable
     */
    public static @NotNull CoreDiagnosticRegistration registerDiagnosticMessages(@Nullable Plugin owner,
            @Nullable CoreDiagnosticMessages messages) { return EmakiCoreLibApiDelegate.registerDiagnosticMessages(owner, messages); }

    /** Publishes currently callable optional capabilities. Publication is all-or-nothing on ownership conflict. Close the handle before uninstalling the provider bridge; it is inactive when unavailable
     */
    public static @NotNull CapabilityRegistration publishCapabilities(@Nullable Plugin owner,
            @Nullable Set<ApiCapability> capabilities) { return EmakiCoreLibApiDelegate.publishCapabilities(owner, capabilities); }

    /** Revokes every capability published by {@code owner}
     * @param owner the publishing plugin
     * @return how many capabilities were revoked; {@code 0} when EmakiCoreLib is unavailable
     */
    public static int revokeCapabilities(@Nullable Plugin owner) { return EmakiCoreLibApiDelegate.revokeCapabilities(owner); }

    /** Tests an optional capability from any thread. Keep provider calls inside the guarded branch so absent optional methods are not eagerly resolved; build ids with {@link ApiCapability#of(String)}
     */
    public static boolean hasCapability(@Nullable ApiCapability capability) { return EmakiCoreLibApiDelegate.hasCapability(capability); }

    /** {@return every published capability, immutable; empty when EmakiCoreLib is unavailable} */
    public static @NotNull Set<ApiCapability> capabilities() { return EmakiCoreLibApiDelegate.capabilities(); }

    /** Lists the capabilities published by one plugin
     * @param pluginName the publishing plugin's name, matched case-insensitively
     * @return that plugin's capabilities, immutable; empty when unknown or unavailable
     */
    public static @NotNull Set<ApiCapability> capabilitiesOf(@Nullable String pluginName) { return EmakiCoreLibApiDelegate.capabilitiesOf(pluginName); }

    /** Runs {@code callback} once when a module becomes ready. If already ready, it runs synchronously before return and the handle is inactive. Reloads do not re-fire it; use
     * {@link #addModuleListener} for every transition. The callback runs on the publishing thread, so schedule before touching Bukkit state. Owner disable drops pending callbacks
     */
    public static @NotNull ReadinessRegistration whenReady(@Nullable Plugin owner,
            @Nullable String moduleName,
            @Nullable Runnable callback) { return EmakiCoreLibApiDelegate.whenReady(owner, moduleName, callback); }

    /** Reports whether a module has finished loading its data right now.
     * <p>This is the polling counterpart of {@link #whenReady(Plugin, String, Runnable)} and is meant for diagnostics or for a call site that can simply skip its work. Prefer {@code whenReady} for one-off initialisation, and prefer checking at the point of use over caching the answer, since a reload flips it back to {@code false} for the duration of the reload.</p>
     * <p><strong>Thread:</strong> any thread</p>
     * @param moduleName the watched module's plugin name, matched case-insensitively
     * @return whether that module has published a ready state; {@code false} when EmakiCoreLib is unavailable or the module never published anything
     */
    public static boolean isModuleReady(@Nullable String moduleName) { return EmakiCoreLibApiDelegate.isModuleReady(moduleName); }

    /** Publishes a module readiness transition through the shared registry. No-ops when CoreLib is unavailable. */
    public static void publishModuleReadiness(@Nullable String moduleName, @Nullable ModuleReadinessPhase phase) {
        EmakiCoreLibApiDelegate.publishModuleReadiness(moduleName, phase);
    }

    /** Registers a listener for every readiness transition. The same owner/module registration replaces the previous listener and does not emit the current state immediately; query {@link #isModuleReady} when needed. The listener runs on the publishing thread until the handle closes or owner disables
     */
    public static @NotNull ReadinessRegistration addModuleListener(@Nullable Plugin owner,
            @Nullable String moduleName,
            @Nullable ModuleReadinessListener listener) { return EmakiCoreLibApiDelegate.addModuleListener(owner, moduleName, listener); }

    /** Registers one animation definition into EmakiCoreLib's shared animation registry.
     * <p>A definition carries timing and keyframes only; rendering the underlying model animation is the consumer's job through its own model backend bridge, driven by {@link AnimationListener#onPlay}. Keep the handle and close it on disable. Unlike the action stage table, the animation definition registry survives an EmakiCoreLib reload, so no rebuild callback is required</p>
     * @param owner      plugin that owns the definition lifecycle
     * @param definition the animation definition; invalid definitions fail with a stable reason key
     * @return a revocable handle; an inactive handle when EmakiCoreLib is unavailable
     */
    public static @NotNull AnimationRegistration registerAnimation(@Nullable Plugin owner,
            @Nullable AnimationDefinition definition) { return EmakiCoreLibApiDelegate.registerAnimation(owner, definition); }

    /** Starts one playback of a registered animation on an entity.
     * <p>May be called from any thread. The future completes when the playback has been accepted or rejected; its completion thread is not guaranteed. Rejections are structured: unknown definition, owner disabled, or a
     * {@link emaki.jiuwu.craft.corelib.api.animation.AnimationConflictPolicy#REJECT} conflict. A higher-priority playback pre-empts the current one; equal priorities follow the definition's conflict policy.</p>
     * <p>Keyframe action lines run with {@code context} as their execution input (the playing entity is added as caster when the context has none). Bukkit access inside keyframes happens on the entity's owner thread</p>
     * @param owner        plugin that owns the playback lifecycle
     * @param entity       the entity to animate
     * @param definitionId registered definition id, matched case-insensitively
     * @param context      execution context for keyframe action lines; defaults when {@code null}
     * @return a future carrying the playback handle or a structured failure
     */
    public static @NotNull CompletableFuture<EmakiResult<AnimationPlaybackHandle>> playAnimationAsync(
            @Nullable Plugin owner,
            @Nullable Entity entity,
            @Nullable String definitionId,
            @Nullable CoreActionExecutionContext context) { return EmakiCoreLibApiDelegate.playAnimationAsync(owner, entity, definitionId, context); }

    /** Stops the playback of one definition on one entity, if any
     * @param owner        plugin that owns the playback
     * @param entity       the animated entity
     * @param definitionId definition id, matched case-insensitively; {@code null} or blank stops all playbacks owned by {@code owner} on that entity
     * @return whether a live playback was stopped
     */
    public static boolean stopAnimation(@Nullable Plugin owner,
            @Nullable Entity entity,
            @Nullable String definitionId) { return EmakiCoreLibApiDelegate.stopAnimation(owner, entity, definitionId); }

    /** Registers an animation playback listener.
     * <p>Callbacks run on the playing entity's owner thread. The same owner replaces its previous listener; owner disable removes it automatically. Keep and close the handle when the listener is retired independently</p>
     * @param owner    plugin that owns the listener lifecycle
     * @param listener the listener
     * @return a revocable handle; an inactive handle when EmakiCoreLib is unavailable
     */
    public static @NotNull AnimationRegistration addAnimationListener(@Nullable Plugin owner,
            @Nullable AnimationListener listener) { return EmakiCoreLibApiDelegate.addAnimationListener(owner, listener); }

    /** Bridge contract implemented by EmakiCoreLib. Third-party plugins must not implement it
     */
    @ApiStatus.NonExtendable
    public interface Bridge {

        /** {@return availability and identity metadata; must never be {@code null}} */
        @NotNull
        emaki.jiuwu.craft.corelib.api.contract.ApiStatus status();

        /** {@return the vanilla dialog layer} */
        @NotNull
        CoreLibDialogs dialogs();

        /** {@return the Folia-safe scheduling view} */
        @NotNull
        EmakiScheduling scheduling();

        /** Backs {@link EmakiCoreLibApi#registerMetrics(JavaPlugin, int)}. */
        default @NotNull MetricsRegistration registerMetrics(@Nullable JavaPlugin plugin, int pluginId) {
            return MetricsRegistration.unavailable(plugin, pluginId);
        }

        /** Backs {@link EmakiCoreLibApi#worldMountSupport()}. A default {@code null} keeps a newer API facade safe when it encounters an older runtime bridge that does not implement it yet
         * @return the shared world mount support
         */
        @Nullable
        default WorldMountSupport worldMountSupport() {
            return null;
        }

        /** Backs {@link EmakiCoreLibApi#commandMapGuard()}. A default {@code null} keeps a newer API facade safe when it encounters an older runtime bridge that does not implement it yet
         * @return the shared command map guard
         */
        @Nullable
        default CommandMapGuard commandMapGuard() {
            return null;
        }

        /** Backs {@link EmakiCoreLibApi#itemDisplayName(String)} by parsing the shorthand and asking the registered item source providers to name it. A blank or unparseable input is reported as invalid input; an unresolvable but non-blank input echoes the given text as a {@code Partial}
         * @param itemSource item source shorthand
         * @return the unified MiniMessage display name
         */
        @NotNull
        EmakiResult<String> itemDisplayName(@Nullable String itemSource);

        /** Backs {@link EmakiCoreLibApi#itemDisplayName(ItemStack)} by identifying the stack's source and naming it. A {@code null} or air stack is reported as invalid input; when no provider names it, the stack's own effective name text is returned as a {@code Partial}, or {@code NOT_FOUND} when even that is blank
         * @param itemStack the stack to inspect
         * @return the unified MiniMessage display name
         */
        @NotNull
        EmakiResult<String> itemDisplayName(@Nullable ItemStack itemStack);

        /** Backs {@link EmakiCoreLibApi#createConfiguredItem(ConfiguredItemDefinition, Map)}. The facade substitutes an empty map for a {@code null} {@code replacements} before calling. When the runtime's configured item service is not yet built, the result carries an unavailable issue rather than throwing
         * @param definition   the configured definition
         * @param replacements placeholder substitutions
         * @return the build outcome with diagnostics
         */
        @NotNull
        ItemBuildResult createConfiguredItem(@Nullable ConfiguredItemDefinition definition,
                @Nullable Map<String, ?> replacements);

        /** Backs {@link EmakiCoreLibApi#applyConfiguredItem(ItemStack, ConfiguredItemDefinition, Map)}. The facade substitutes an empty map for a {@code null} {@code replacements} before calling. When the runtime's configured item service is not yet built, the result carries an unavailable issue rather than throwing
         * @param itemStack    the stack to patch
         * @param definition   the configured definition
         * @param replacements placeholder substitutions
         * @return the patch outcome with diagnostics
         */
        @NotNull
        ItemBuildResult applyConfiguredItem(@Nullable ItemStack itemStack,
                @Nullable ConfiguredItemDefinition definition,
                @Nullable Map<String, ?> replacements);

        /** {@return the current runtime and catalog component capabilities} */
        @NotNull
        List<ItemComponentCapability> itemComponentCapabilities();

        /** Backs {@link EmakiCoreLibApi#executeActionLineAsync(Plugin, String, CoreActionExecutionContext)}. A default unavailable result keeps a newer API facade safe when it encounters an older runtime bridge that does not implement the execution boundary yet
         * @param owner plugin that owns the execution lifecycle
         * @param line one complete action pipeline line
         * @param context immutable execution input
         * @return the structured execution result
         */
        @NotNull
        default CompletableFuture<CoreActionExecutionResult> executeActionLineAsync(
                @Nullable Plugin owner,
                @Nullable String line,
                @Nullable CoreActionExecutionContext context) {
            return CompletableFuture.completedFuture(
                    CoreActionExecutionResult.unavailable("action.execution.runtime_unsupported"));
        }

        /** {@return immutable metadata for every registered action stage} */
        @NotNull
        default List<CoreActionStageDescriptor> actionStages() {
            return List.of();
        }

        /** {@return one stage descriptor, or an empty optional} */
        @NotNull
        default Optional<CoreActionStageDescriptor> actionStage(@Nullable String stageId) {
            return Optional.empty();
        }

        /** {@return immutable metadata for every registered action trigger} */
        @NotNull
        default List<CoreActionTriggerDescriptor> actionTriggers() {
            return List.of();
        }

        /** {@return one trigger descriptor, or an empty optional} */
        @NotNull
        default Optional<CoreActionTriggerDescriptor> actionTrigger(@Nullable String triggerId) {
            return Optional.empty();
        }

        /** Backs {@link EmakiCoreLibApi#registerActionStage(Plugin, CoreActionStage)} by delegating to the runtime stage registry. Returns an inactive handle carrying a stable {@code reasonKey} when the registry has not been built yet, instead of throwing
         * @param owner plugin that owns the stage lifecycle
         * @param stage the action stage implementation
         * @return a revocable handle
         */
        @NotNull
        CoreStageRegistration registerActionStage(@Nullable Plugin owner, @Nullable CoreActionStage stage);

        /** Backs {@link EmakiCoreLibApi#registerActionSource(Plugin, CoreActionSource)} by delegating to the runtime stage registry. Returns an inactive handle carrying a stable {@code reasonKey} when the registry has not been built yet, instead of throwing
         * @param owner plugin that owns the stage lifecycle
         * @param source the source stage implementation
         * @return a revocable handle
         */
        @NotNull
        CoreStageRegistration registerActionSource(@Nullable Plugin owner, @Nullable CoreActionSource source);

        /** Backs {@link EmakiCoreLibApi#registerActionGate(Plugin, CoreActionGate)} by delegating to the runtime stage registry. Returns an inactive handle carrying a stable {@code reasonKey} when the registry has not been built yet, instead of throwing
         * @param owner plugin that owns the stage lifecycle
         * @param gate the gate stage implementation
         * @return a revocable handle
         */
        @NotNull
        CoreStageRegistration registerActionGate(@Nullable Plugin owner, @Nullable CoreActionGate gate);

        /** Backs {@link EmakiCoreLibApi#registerActionTrigger(Plugin, CoreActionTrigger)} by delegating to the runtime trigger registry. Returns an inactive handle carrying a stable {@code reasonKey} when the registry has not been built yet, instead of throwing
         * @param owner plugin that owns the trigger lifecycle
         * @param trigger the trigger declaration
         * @return a revocable handle
         */
        @NotNull
        CoreTriggerRegistration registerActionTrigger(@Nullable Plugin owner,
                @Nullable CoreActionTrigger trigger);

        /** Backs {@link EmakiCoreLibApi#builtinTriggerEnabled(String)} by reading the runtime triggers configuration
         * @param triggerId bare built-in trigger id
         * @return whether the trigger is enabled
         */
        default boolean builtinTriggerEnabled(@Nullable String triggerId) {
            return true;
        }

        /** Backs {@link EmakiCoreLibApi#subscribeCron(Plugin, String, String, int, CoreTriggerHandler)} by scheduling through the runtime cron scheduler. An unparsable expression resolves to an inactive handle carrying a stable {@code reasonKey}
         * @param owner plugin that owns the schedule lifecycle
         * @param triggerId trigger id reported to the handler
         * @param expression cron expression
         * @param maxExecutions maximum number of runs, or {@code 0} for unlimited
         * @param handler callback invoked on each run
         * @return a revocable handle
         */
        default @NotNull CoreCronSubscription subscribeCron(@Nullable Plugin owner,
                @Nullable String triggerId,
                @Nullable String expression,
                int maxExecutions,
                @Nullable CoreTriggerHandler handler) {
            return CoreCronSubscription.unavailable("corelib_unavailable");
        }

        /** Backs {@link EmakiCoreLibApi#subscribeTrigger(Plugin, String, boolean, CoreTriggerHandler)} by adding an owner-scoped subscription to the built-in trigger centre. A non-built-in id resolves to an inactive handle rather than throwing
         * @param owner plugin that owns the subscription lifecycle
         * @param triggerId bare built-in trigger id
         * @param cancelable whether this subscriber may cancel the original event
         * @param handler callback invoked on each firing
         * @return a revocable handle
         */
        default @NotNull CoreTriggerSubscription subscribeTrigger(@Nullable Plugin owner,
                @Nullable String triggerId,
                boolean cancelable,
                @Nullable CoreTriggerHandler handler) {
            return CoreTriggerSubscription.unavailable("corelib_unavailable");
        }

        /** Backs {@link EmakiCoreLibApi#registerDeathContext(Plugin, CoreDeathContextProvider)} by storing the provider in the built-in trigger centre. One owner holds at most one provider; a {@code null} provider resolves to an inactive handle
         * @param owner plugin that owns the provider lifecycle
         * @param provider the contributor of extra death variables
         * @return a revocable handle
         */
        default @NotNull CoreDeathContextRegistration registerDeathContext(@Nullable Plugin owner,
                @Nullable CoreDeathContextProvider provider) {
            return CoreDeathContextRegistration.unavailable("corelib_unavailable");
        }

        /** Backs {@link EmakiCoreLibApi#dispatchTriggerAsync(Plugin, String, CoreTriggerDispatch)} by resolving the trigger contract and running the supplied lines through the pipeline. An unregistered id resolves to a {@code notFound} failure rather than a permissive run
         * @param owner plugin dispatching the moment
         * @param triggerId the registered, namespaced trigger id
         * @param dispatch what fired, for whom, with what values
         * @return a future carrying the run outcome
         */
        @NotNull
        CompletableFuture<EmakiResult<Unit>> dispatchTriggerAsync(
                @Nullable Plugin owner,
                @Nullable String triggerId,
                @Nullable CoreTriggerDispatch dispatch);

        /** Backs {@link EmakiCoreLibApi#onStageRegistryRebuilt(Plugin, Runnable)} by storing the callback in the runtime's rebuild listener table. Registering twice for one owner replaces the previous callback; callbacks are dropped when the owning plugin is disabled
         * @param owner plugin whose stages need re-registering after a reload
         * @param reregister the registration routine to re-run
         * @return whether the callback was accepted
         */
        boolean onStageRegistryRebuilt(@Nullable Plugin owner, @Nullable Runnable reregister);

        /** Backs {@link EmakiCoreLibApi#addStageRegistryRebuildListener(Plugin, Runnable)} with an independent owner-scoped registration
         */
        @NotNull
        default CoreStageRebuildRegistration addStageRegistryRebuildListener(@Nullable Plugin owner,
                @Nullable Runnable reregister) {
            return CoreStageRebuildRegistration.inactive();
        }

        /** Backs {@link EmakiCoreLibApi#registerTargetCondition(Plugin, CoreTargetCondition)} by delegating to the runtime target condition registry. An older runtime bridge that predates the target selector returns an inactive handle instead of throwing
         * @param owner     plugin that owns the condition lifecycle
         * @param condition the condition implementation
         * @return a revocable handle
         */
        @NotNull
        default CoreTargetRegistration registerTargetCondition(@Nullable Plugin owner,
                @Nullable CoreTargetCondition condition) {
            return CoreTargetRegistration.unavailable(condition == null ? "" : condition.id(),
                    "action.register.runtime_unsupported");
        }

        /** Backs {@link EmakiCoreLibApi#registerTargetIdentityProvider(Plugin, CoreTargetIdentityProvider)} by delegating to the runtime identity registry. An older runtime bridge returns an inactive handle instead of throwing
         * @param owner    plugin that owns the provider lifecycle
         * @param provider the identity provider
         * @return a revocable handle
         */
        @NotNull
        default CoreTargetRegistration registerTargetIdentityProvider(@Nullable Plugin owner,
                @Nullable CoreTargetIdentityProvider provider) {
            return CoreTargetRegistration.unavailable(provider == null ? "" : provider.systemId(),
                    "action.register.runtime_unsupported");
        }

        /** Backs {@link EmakiCoreLibApi#registerCondition(Plugin, CoreCondition)} by delegating to the runtime condition type registry. An older runtime bridge returns an inactive handle instead of throwing
         * @param owner     plugin that owns the condition lifecycle
         * @param condition the condition implementation
         * @return a revocable handle
         */
        @NotNull
        default CoreConditionRegistration registerCondition(@Nullable Plugin owner,
                @Nullable CoreCondition condition) {
            return CoreConditionRegistration.unavailable(condition == null ? "" : condition.id(),
                    "condition.register.runtime_unsupported");
        }

        /** Backs {@link EmakiCoreLibApi#registerDiagnosticMessages(Plugin, CoreDiagnosticMessages)} by delegating to the runtime diagnostic message registry. An older runtime bridge returns an inactive handle instead of throwing
         * @param owner    plugin that owns the diagnostic keys
         * @param messages resolver reading the owner's own lang resources
         * @return a revocable handle
         */
        @NotNull
        default CoreDiagnosticRegistration registerDiagnosticMessages(@Nullable Plugin owner,
                @Nullable CoreDiagnosticMessages messages) {
            return CoreDiagnosticRegistration.unavailable("diagnostic.register.runtime_unsupported");
        }

        /** Backs {@link EmakiCoreLibApi#publishCapabilities(Plugin, Set)} by delegating to the runtime capability registry. Publication is all-or-nothing: a capability already owned by another plugin fails the whole batch and names the first owner through
         * {@link CapabilityRegistration#reasonKey()}
         * @param owner plugin that owns the capability lifecycle
         * @param capabilities the capabilities to publish
         * @return a revocable handle
         */
        @NotNull
        CapabilityRegistration publishCapabilities(@Nullable Plugin owner,
                @Nullable Set<ApiCapability> capabilities);

        /** Backs {@link EmakiCoreLibApi#revokeCapabilities(Plugin)} by revoking every capability the given owner published
         * @param owner the publishing plugin
         * @return how many capabilities were revoked
         */
        int revokeCapabilities(@Nullable Plugin owner);

        /** Backs {@link EmakiCoreLibApi#hasCapability(ApiCapability)}. Callable from any thread
         * @param capability the capability to test
         * @return whether it is published and its owner is still enabled
         */
        boolean hasCapability(@Nullable ApiCapability capability);

        /**
         * {@return every published capability}
         * <p>The facade defensively copies this into an immutable set before handing it out
         */
        @NotNull
        Set<ApiCapability> capabilities();

        /** Backs {@link EmakiCoreLibApi#capabilitiesOf(String)}, matching the plugin name case-insensitively. The facade defensively copies the result into an immutable set
         * @param pluginName the publishing plugin's name
         * @return that plugin's capabilities
         */
        @NotNull
        Set<ApiCapability> capabilitiesOf(@Nullable String pluginName);

        /** Backs {@link EmakiCoreLibApi#whenReady(Plugin, String, Runnable)} by delegating to the runtime readiness registry. Runs the callback synchronously and returns an inactive handle when the module is already ready
         * @param owner      plugin that owns the callback lifecycle
         * @param moduleName the watched module's plugin name
         * @param callback   what to run once that module's data is loaded
         * @return a revocable handle
         */
        @NotNull
        ReadinessRegistration whenReady(@Nullable Plugin owner,
                @Nullable String moduleName,
                @Nullable Runnable callback);

        /** Backs {@link EmakiCoreLibApi#isModuleReady(String)}, matching the plugin name case-insensitively. Callable from any thread
         * @param moduleName the watched module's plugin name
         * @return whether that module has published a ready state
         */
        boolean isModuleReady(@Nullable String moduleName);

        /** Backs {@link EmakiCoreLibApi#publishModuleReadiness(String, ModuleReadinessPhase)}. */
        default void publishModuleReadiness(@Nullable String moduleName, @Nullable ModuleReadinessPhase phase) {
        }

        /** Backs {@link EmakiCoreLibApi#addModuleListener(Plugin, String, ModuleReadinessListener)} by delegating to the runtime readiness registry. Replaces that owner's previous listener for the same module and does not invoke it at registration time
         * @param owner      plugin that owns the listener lifecycle
         * @param moduleName the watched module's plugin name
         * @param listener   what to notify on every transition
         * @return a revocable handle
         */
        @NotNull
        ReadinessRegistration addModuleListener(@Nullable Plugin owner,
                @Nullable String moduleName,
                @Nullable ModuleReadinessListener listener);

        /** Backs {@link EmakiCoreLibApi#registerAnimation(Plugin, AnimationDefinition)}. An older runtime bridge that predates the animation subsystem returns an inactive handle instead of throwing
         * @param owner      plugin that owns the definition lifecycle
         * @param definition the animation definition
         * @return a revocable handle
         */
        @NotNull
        default AnimationRegistration registerAnimation(@Nullable Plugin owner,
                @Nullable AnimationDefinition definition) {
            return AnimationRegistration.unavailable("animation.runtime_unsupported");
        }

        /** Backs {@link EmakiCoreLibApi#playAnimationAsync(Plugin, Entity, String, CoreActionExecutionContext)}. An older runtime bridge returns an unavailable future instead of throwing
         * @param owner        plugin that owns the playback lifecycle
         * @param entity       the entity to animate
         * @param definitionId registered definition id
         * @param context      execution context for keyframe action lines
         * @return a future carrying the playback handle or a structured failure
         */
        @NotNull
        default CompletableFuture<EmakiResult<AnimationPlaybackHandle>> playAnimationAsync(@Nullable Plugin owner,
                @Nullable Entity entity,
                @Nullable String definitionId,
                @Nullable CoreActionExecutionContext context) {
            return CompletableFuture.completedFuture(EmakiResult.unavailable());
        }

        /** Backs {@link EmakiCoreLibApi#stopAnimation(Plugin, Entity, String)}. An older runtime bridge returns {@code false}
         * @param owner        plugin that owns the playback
         * @param entity       the animated entity
         * @param definitionId definition id, or blank to stop all of the owner's playbacks on the entity
         * @return whether a live playback was stopped
         */
        default boolean stopAnimation(@Nullable Plugin owner, @Nullable Entity entity, @Nullable String definitionId) {
            return false;
        }

        /** Backs {@link EmakiCoreLibApi#addAnimationListener(Plugin, AnimationListener)}. An older runtime bridge returns an inactive handle instead of throwing
         * @param owner    plugin that owns the listener lifecycle
         * @param listener the listener
         * @return a revocable handle
         */
        @NotNull
        default AnimationRegistration addAnimationListener(@Nullable Plugin owner, @Nullable AnimationListener listener) {
            return AnimationRegistration.unavailable("animation.runtime_unsupported");
        }

        default <T> T requireService(Class<T> type) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default <T> T getService(@Nullable Class<T> type) {
            return null;
        }

        default @NotNull ItemSourceAccess itemSourceService() {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @NotNull ConfiguredItemAccess configuredItemService() {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @NotNull FurnitureEventAccess furnitureEventRelay() {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @NotNull AsyncYamlAccess asyncYamlFiles() {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @NotNull AsyncYamlAccess asyncYamlFiles(@Nullable Plugin owner) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @NotNull AsyncFileAccess.FileScope asyncFileScope(@Nullable Plugin owner) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @NotNull MessageAccess createModuleMessageAccess(JavaPlugin plugin, LanguageAccess language, String defaultPrefix, boolean includePrefixInLogs) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @NotNull MessageAccess createModuleMessageAccess(JavaPlugin plugin, LanguageAccess language, String defaultPrefix) {
            return createModuleMessageAccess(plugin, language, defaultPrefix, false);
        }

        default @NotNull MessageAccess createModuleMessageAccess(JavaPlugin plugin, String defaultPrefix, Function<String, String> messageResolver, BiFunction<String, Map<String, ?>, String> replacementResolver, boolean includePrefixInLogs) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @NotNull DebugLoggerAccess createModuleDebugLogger(JavaPlugin plugin, LanguageAccess language) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @NotNull BootstrapAccess createBootstrapService(JavaPlugin plugin, MessageAccess messages,
                List<String> versionedFiles, List<String> staticFiles, List<String> defaultDataFiles,
                List<String> extraDirectories, BootstrapHooks hooks) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @NotNull EconomyManager createEconomyManager(JavaPlugin plugin) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @NotNull NamespaceRegistry namespaceRegistry() {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @NotNull LanguageAccess createModuleLanguageAccess(@NotNull JavaPlugin plugin) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default <K, V> @NotNull CacheManager<K, V> createCacheManager(int maxSize, long expireAfterAccessMillis) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @Nullable String applyPlaceholderApi(@Nullable Player player, @NotNull String text) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default boolean isScriptEngineAvailable() {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @NotNull emaki.jiuwu.craft.corelib.api.script.host.ScriptHost createScriptHost(@Nullable org.bukkit.plugin.Plugin owner, @NotNull java.nio.file.Path scriptsDirectory, @NotNull emaki.jiuwu.craft.corelib.api.script.host.ScriptHostSettings settings, @NotNull java.util.Map<String, Object> bindings) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @Nullable CoreLibConfig configModel() {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @Nullable Plugin ownerPlugin() {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @NotNull TextDisplayService createTextDisplayService(@NotNull Plugin owner, @Nullable String backendName,
                @Nullable DisplayRuntimeSettings settings, @NotNull EmakiScheduling dispatcher) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @NotNull ItemDisplayService createItemDisplayService(@NotNull Plugin owner, @Nullable String backendName,
                @Nullable DisplayRuntimeSettings settings, @NotNull EmakiScheduling dispatcher) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @NotNull List<EditorFieldSpec> structuralEditorSpecs(@Nullable YamlTextDocument draft,
                @Nullable String[] base, @Nullable List<EditorFieldSpec> curated) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default @NotNull String describeEditorValue(@Nullable Object value) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }
        default @NotNull emaki.jiuwu.craft.corelib.api.editor.EditorHost createEditorService(org.bukkit.plugin.java.JavaPlugin plugin, emaki.jiuwu.craft.corelib.api.gui.GuiService gui, emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader templates, emaki.jiuwu.craft.corelib.api.text.MessageAccess messages, emaki.jiuwu.craft.corelib.api.chat.ChatInputService chatInput, emaki.jiuwu.craft.corelib.api.editor.EditorModule module) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default String renderPapi(Player player, String text, DebugLoggerAccess debugLogger, String source) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default String setPlaceholders(Player player, String text) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default ExpressionAccess expressionAccess() {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default boolean registerPlaceholderExpansion(@NotNull AbstractEmakiPlaceholderExpansion expansion) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }

        default void unregisterPlaceholderExpansion(@NotNull AbstractEmakiPlaceholderExpansion expansion) {
            throw new IllegalStateException("插件 EmakiCoreLib 未加载");
        }
    }
}
