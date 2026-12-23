package emaki.jiuwu.craft.structure;

import emaki.jiuwu.craft.corelib.api.bootstrap.BootstrapAccess;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.runtime.RuntimeComponents;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.yaml.YamlConfigLoader;
import emaki.jiuwu.craft.structure.command.StructureCommandRouter;
import emaki.jiuwu.craft.structure.config.AppConfig;
import emaki.jiuwu.craft.structure.furniture.FurnitureSidecarRepository;
import emaki.jiuwu.craft.structure.generate.BlockEntityWriter;
import emaki.jiuwu.craft.structure.generate.GenerationFinalizer;
import emaki.jiuwu.craft.structure.generate.GenerationScheduler;
import emaki.jiuwu.craft.structure.generate.GenerationService;
import emaki.jiuwu.craft.structure.generate.StructureReplaceListener;
import emaki.jiuwu.craft.structure.integration.CustomBlockIdAdapter;
import emaki.jiuwu.craft.structure.integration.FurnitureIdAdapter;
import emaki.jiuwu.craft.structure.multiblock.MultiblockRepository;
import emaki.jiuwu.craft.structure.multiblock.MultiblockService;
import emaki.jiuwu.craft.structure.rollback.RollbackService;
import emaki.jiuwu.craft.structure.selection.SelectionManager;
import emaki.jiuwu.craft.structure.spawn.SpawnExecutor;
import emaki.jiuwu.craft.structure.spawn.SpawnQueue;
import emaki.jiuwu.craft.structure.spawn.SpawnSidecarRepository;
import emaki.jiuwu.craft.structure.template.StructureTemplateCache;
import emaki.jiuwu.craft.structure.template.TemplateRepository;

import java.util.Map;

record StructureRuntimeComponents(
        MessageAccess messageService,
        LanguageAccess languageLoader,
        EmakiScheduling scheduling,
        YamlConfigLoader<AppConfig> appConfigLoader,
        BootstrapAccess bootstrapService,
        TemplateRepository templateRepository,
        StructureTemplateCache templateCache,
        SpawnSidecarRepository spawnSidecars,
        SpawnQueue spawnQueue,
        SpawnExecutor spawnExecutor,
        SelectionManager selectionManager,
        GenerationScheduler generationScheduler,
        BlockEntityWriter blockEntityWriter,
        RollbackService rollbackService,
        GenerationFinalizer generationFinalizer,
        GenerationService generationService,
        StructureReplaceListener replaceListener,
        StructureCommandRouter commandRouter,
        CustomBlockIdAdapter customBlockAdapter,
        FurnitureIdAdapter furnitureAdapter,
        FurnitureSidecarRepository furnitureSidecars,
        MultiblockRepository multiblockRepository,
        MultiblockService multiblockService
) implements RuntimeComponents {

    @Override
    public Map<Class<?>, Object> services() {
        return RuntimeComponents.services(
                RuntimeComponents.component(MessageAccess.class, messageService),
                RuntimeComponents.component(LanguageAccess.class, languageLoader),
                RuntimeComponents.component(EmakiScheduling.class, scheduling),
                RuntimeComponents.component(BootstrapAccess.class, bootstrapService),
                RuntimeComponents.component(TemplateRepository.class, templateRepository),
                RuntimeComponents.component(GenerationService.class, generationService),
                RuntimeComponents.component(MultiblockService.class, multiblockService),
                RuntimeComponents.component(CustomBlockIdAdapter.class, customBlockAdapter),
                RuntimeComponents.component(FurnitureIdAdapter.class, furnitureAdapter));
    }
}
