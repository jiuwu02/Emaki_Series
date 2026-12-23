package emaki.jiuwu.craft.mobs;

import emaki.jiuwu.craft.corelib.api.bootstrap.BootstrapAccess;
import emaki.jiuwu.craft.corelib.api.chat.ChatInputService;
import emaki.jiuwu.craft.corelib.api.editor.EditorHost;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.gui.GuiService;
import emaki.jiuwu.craft.corelib.api.gui.GuiTemplateLoader;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.runtime.RuntimeComponents;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.mobs.config.AppConfig;
import emaki.jiuwu.craft.mobs.listener.MobDropHandler;
import emaki.jiuwu.craft.mobs.listener.MobTriggerListener;
import emaki.jiuwu.craft.mobs.loader.MobDefinitionYamlLoader;
import emaki.jiuwu.craft.mobs.loader.MobSpec;
import emaki.jiuwu.craft.mobs.loot.LootTableDefinition;
import emaki.jiuwu.craft.mobs.loot.LootTableYamlLoader;
import emaki.jiuwu.craft.mobs.service.ComponentMapper;
import emaki.jiuwu.craft.mobs.service.MobFactory;
import emaki.jiuwu.craft.mobs.loader.SpawnRuleLoader;
import emaki.jiuwu.craft.mobs.service.MobIdentifier;
import emaki.jiuwu.craft.mobs.skill.HealthPhaseTracker;
import emaki.jiuwu.craft.mobs.skill.MobSkillExecutor;
import emaki.jiuwu.craft.mobs.display.BossBarManager;
import emaki.jiuwu.craft.mobs.provider.MobAttributeRegistrar;
import emaki.jiuwu.craft.mobs.model.MobModelManager;
import emaki.jiuwu.craft.mobs.service.MobRefreshService;
import emaki.jiuwu.craft.mobs.selector.ScoreSnapshotService;
import emaki.jiuwu.craft.mobs.selector.TargetSelectorConfig;
import emaki.jiuwu.craft.mobs.selector.TargetSelectorLoader;
import emaki.jiuwu.craft.mobs.selector.TargetSelectorService;
import emaki.jiuwu.craft.mobs.spawner.AutonomousSpawnHandler;
import emaki.jiuwu.craft.mobs.spawner.NaturalSpawnHandler;
import emaki.jiuwu.craft.mobs.spawner.SpawnRule;
import emaki.jiuwu.craft.mobs.spawner.SpawnRuleDispatcher;
import emaki.jiuwu.craft.mobs.spawner.TypeOverrideApplicator;
import emaki.jiuwu.craft.mobs.apiimpl.DefaultMobExtensions;
import emaki.jiuwu.craft.mobs.editor.MobsEditorModule;
import emaki.jiuwu.craft.mobs.threat.ThreatTableManager;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

record MobsRuntimeComponents(
        MessageAccess messageService,
        LanguageAccess languageLoader,
        EmakiScheduling scheduling,
        MobDefinitionYamlLoader mobDefinitionLoader,
        TargetSelectorLoader targetSelectorLoader,
        AtomicReference<TargetSelectorConfig> targetSelectorRegistry,
        ScoreSnapshotService scoreSnapshotService,
        TargetSelectorService targetSelectorService,
        ComponentMapper componentMapper,
        MobIdentifier mobIdentifier,
        MobFactory mobFactory,
        YamlConfigLoader<AppConfig> appConfigLoader,
        BootstrapAccess bootstrapService,
        AtomicReference<Map<String, MobSpec>> mobRegistry,
        LootTableYamlLoader lootTableLoader,
        AtomicReference<Map<String, LootTableDefinition>> lootRegistry,
        MobDropHandler mobDropHandler,
        SpawnRuleLoader spawnRuleLoader,
        AtomicReference<List<SpawnRule>> spawnRegistry,
        SpawnRuleDispatcher spawnRuleDispatcher,
        NaturalSpawnHandler naturalSpawnHandler,
        AutonomousSpawnHandler autonomousSpawnHandler,
        MobSkillExecutor mobSkillExecutor,
        HealthPhaseTracker healthPhaseTracker,
        MobTriggerListener mobTriggerListener,
        TypeOverrideApplicator typeOverrideApplicator,
        MobRefreshService mobRefreshService,
        ThreatTableManager threatTableManager,
        BossBarManager bossBarManager,
        MobAttributeRegistrar mobAttributeRegistrar,
        MobModelManager mobModelManager,
        DefaultMobExtensions mobExtensions,
        GuiService guiService,
        GuiTemplateLoader guiTemplateLoader,
        ChatInputService chatInputService,
        MobsEditorModule editorModule,
        EditorHost editorService
) implements RuntimeComponents {

    @Override
    public Map<Class<?>, Object> services() {
        return RuntimeComponents.services(
                RuntimeComponents.component(MessageAccess.class, messageService),
                RuntimeComponents.component(LanguageAccess.class, languageLoader),
                RuntimeComponents.component(EmakiScheduling.class, scheduling),
                RuntimeComponents.component(BootstrapAccess.class, bootstrapService),
                RuntimeComponents.component(MobDefinitionYamlLoader.class, mobDefinitionLoader),
                RuntimeComponents.component(ComponentMapper.class, componentMapper),
                RuntimeComponents.component(MobIdentifier.class, mobIdentifier),
                RuntimeComponents.component(MobFactory.class, mobFactory));
    }
}
