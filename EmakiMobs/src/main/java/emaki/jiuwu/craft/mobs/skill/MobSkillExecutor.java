package emaki.jiuwu.craft.mobs.skill;

import emaki.jiuwu.craft.corelib.api.CoreLibHost;
import emaki.jiuwu.craft.corelib.api.action.pipeline.ActionEngine;
import emaki.jiuwu.craft.corelib.api.action.pipeline.PipelineContext;
import emaki.jiuwu.craft.corelib.api.action.pipeline.compile.CompiledPipeline;
import emaki.jiuwu.craft.corelib.api.action.CoreActionKey;
import emaki.jiuwu.craft.corelib.api.action.CoreActionSubject;
import emaki.jiuwu.craft.mobs.api.event.EmakiMobSkillTriggerEvent;
import emaki.jiuwu.craft.mobs.loader.MobSpec;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import org.bukkit.entity.LivingEntity;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Logger;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import java.util.logging.Level;

public final class MobSkillExecutor {

    private final Map<String, Map<String, List<CompiledPipeline>>> cache = new ConcurrentHashMap<>();

    private final Plugin plugin;
    private final Supplier<Map<String, MobSpec>> mobRegistry;
    private final Logger logger;

    public MobSkillExecutor(Plugin plugin,
                            Supplier<Map<String, MobSpec>> mobRegistry,
                            Logger logger) {
        this.plugin = plugin;
        this.mobRegistry = mobRegistry;
        this.logger = logger;
    }

    public void executeForTrigger(LivingEntity mob, String mobId, String trigger) {
        executeForTrigger(mob, mobId, trigger, Map.of());
    }

    public void executeForTrigger(LivingEntity mob, String mobId, String trigger,
                                   @Nullable Map<CoreActionKey<?>, Object> contextData) {
        ActionEngine engine = engine();
        if (engine == null) {
            return;
        }
        MobSpec spec = mobRegistry.get().get(mobId);
        if (spec == null || spec.actions().isEmpty()) {
            return;
        }
        Map<String, List<CompiledPipeline>> triggerMap =
                cache.computeIfAbsent(mobId, id -> compileMobSkills(engine, id, spec));
        List<CompiledPipeline> pipelines = triggerMap.get(trigger);
        if (pipelines == null || pipelines.isEmpty()) {
            return;
        }
        var triggerEvent = new EmakiMobSkillTriggerEvent(mob, mobId, trigger);
        plugin.getServer().getPluginManager().callEvent(triggerEvent);
        if (triggerEvent.isCancelled()) {
            return;
        }
        CoreActionSubject caster = CoreActionSubject.of(mob);
        PipelineContext context = PipelineContext.root(
                plugin, caster, mob.getLocation(), trigger, false, null);

        if (contextData != null && !contextData.isEmpty()) {
            context = context.withData(contextData);
        }

        for (CompiledPipeline pipeline : pipelines) {
            engine.run(plugin, pipeline, context);
        }
    }

    public void invalidate() {
        cache.clear();
    }

    private Map<String, List<CompiledPipeline>> compileMobSkills(ActionEngine engine,
                                                                   String mobId,
                                                                   MobSpec spec) {
        Map<String, List<CompiledPipeline>> result = new HashMap<>();
        for (Map.Entry<String, List<String>> entry : spec.actions().entrySet()) {
            String trigger = entry.getKey();
            List<String> lines = entry.getValue();
            if (lines.isEmpty()) {
                continue;
            }
            List<CompiledPipeline> compiled = new ArrayList<>(lines.size());
            for (int i = 0; i < lines.size(); i++) {
                ActionEngine.Result r = engine.compile(lines.get(i), null);
                if (r.successful()) {
                    compiled.add(r.pipeline());
                } else {
                    int lineNum = i + 1;
                    LogTags.send(logger, LogTag.SCRIPT, Level.WARNING, "script.skill_compile_error", Map.of("mob", mobId, "trigger", trigger, "line", lineNum, "reason", r.diagnostics()));
                }
            }
            if (!compiled.isEmpty()) {
                result.put(trigger, List.copyOf(compiled));
            }
        }
        return Map.copyOf(result);
    }

    private ActionEngine engine() {
        try {
            CoreLibHost coreLib = EmakiCoreLibApi.requireService(CoreLibHost.class);
            return coreLib == null ? null : coreLib.actionEngine();
        } catch (Exception e) {
            return null;
        }
    }
}
