package emaki.jiuwu.craft.strengthen.loader;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.api.matcher.Matcher;
import emaki.jiuwu.craft.strengthen.EmakiStrengthenPlugin;
import emaki.jiuwu.craft.strengthen.api.model.StrengthenBranchNode;
import emaki.jiuwu.craft.strengthen.api.model.StrengthenRecipe;
import emaki.jiuwu.craft.strengthen.model.StarStageMaterialRule;
import emaki.jiuwu.craft.strengthen.model.StrengthenRecipeParser;
import emaki.jiuwu.craft.corelib.api.log.LogTag;

public final class StrengthenRecipeLoader {

    private final EmakiStrengthenPlugin plugin;
    private final Object stateLock = new Object();
    private final Map<String, StrengthenRecipe> recipes = new LinkedHashMap<>();
    private final Map<String, String> materialCatalog = new LinkedHashMap<>();
    private final Map<String, Map<String, StarStageMaterialRule>> materialRules = new LinkedHashMap<>();
    private final Map<String, Matcher> recipeMatchers = new LinkedHashMap<>();
    private final List<String> issues = new ArrayList<>();

    public StrengthenRecipeLoader(EmakiStrengthenPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        synchronized (stateLock) {
            recipes.clear();
            materialCatalog.clear();
            materialRules.clear();
            recipeMatchers.clear();
            issues.clear();
            File directory = plugin.dataPath("recipes").toFile();
            if (!directory.exists()) {
                try {
                    YamlFiles.ensureDirectory(directory.toPath());
                } catch (IOException exception) {
                    issue("loader.directory_create_failed", Map.of(
                            "type", recipeType(),
                            "path", directory.getAbsolutePath()
                    ));
                    return;
                }
            }
            File[] files = directory.listFiles((dir, name) -> {
                String lower = Texts.lower(name);
                return lower.endsWith(".yml") || lower.endsWith(".yaml");
            });
            if (files == null || files.length == 0) {
                return;
            }
            Arrays.sort(files, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
            for (File file : files) {
                loadFile(file);
            }
        }
    }

    public StrengthenRecipe get(String id) {
        synchronized (stateLock) {
            return Texts.isBlank(id) ? null : recipes.get(Texts.lower(id));
        }
    }

    public Map<String, StrengthenRecipe> all() {
        synchronized (stateLock) {
            return Map.copyOf(new LinkedHashMap<>(recipes));
        }
    }

    public List<StrengthenRecipe> ordered() {
        synchronized (stateLock) {
            return List.copyOf(recipes.values());
        }
    }

    public List<String> issues() {
        synchronized (stateLock) {
            return List.copyOf(issues);
        }
    }

    public Map<String, String> materialCatalog() {
        synchronized (stateLock) {
            return Map.copyOf(new LinkedHashMap<>(materialCatalog));
        }
    }

    public String resolveMaterialToken(String id) {
        synchronized (stateLock) {
            return Texts.isBlank(id) ? null : materialCatalog.get(Texts.lower(id));
        }
    }

    public @NotNull StarStageMaterialRule materialRule(String recipeId, int targetStar, String materialId) {
        return materialRule(recipeId, targetStar, materialId, "");
    }

    public @NotNull StarStageMaterialRule materialRule(String recipeId,
            int targetStar,
            String materialId,
            String branchPath) {
        synchronized (stateLock) {
            Map<String, StarStageMaterialRule> rules = materialRules.get(Texts.lower(recipeId));
            if (rules == null) {
                return StarStageMaterialRule.inert();
            }
            String path = Texts.toStringSafe(branchPath);
            while (true) {
                StarStageMaterialRule rule = rules.get(StarStageMaterialRule.key(path, targetStar, materialId));
                if (rule != null) {
                    return rule;
                }
                if (path.isEmpty()) {
                    return StarStageMaterialRule.inert();
                }
                int separator = path.lastIndexOf('/');
                path = separator < 0 ? "" : path.substring(0, separator);
            }
        }
    }

    public boolean hasMaterialRules() {
        synchronized (stateLock) {
            return !materialRules.isEmpty();
        }
    }

    public @Nullable Matcher recipeMatcher(String recipeId) {
        synchronized (stateLock) {
            return Texts.isBlank(recipeId) ? null : recipeMatchers.get(Texts.lower(recipeId));
        }
    }

    public boolean hasRecipeMatchers() {
        synchronized (stateLock) {
            return !recipeMatchers.isEmpty();
        }
    }

    private void loadFile(File file) {
        try {
            YamlSection configuration = YamlFiles.load(file);
            StrengthenRecipe recipe = StrengthenRecipeParser.parse(configuration);
            if (recipe == null || Texts.isBlank(recipe.id())) {
                issue("loader.invalid_blank_id", Map.of(
                        "type", recipeType(),
                        "file", file.getName()
                ));
                return;
            }
            String recipeId = Texts.lower(recipe.id());
            if (recipes.containsKey(recipeId)) {
                issue("loader.duplicate_id", Map.of(
                        "type", recipeType(),
                        "id", recipe.id(),
                        "file", file.getName()
                ));
                return;
            }
            recipes.put(recipeId, recipe);
            Matcher recipeMatcher = StrengthenRecipeParser.parseRecipeMatcher(configuration);
            if (recipeMatcher != null) {
                recipeMatchers.put(recipeId, recipeMatcher);
            }
            Map<String, StarStageMaterialRule> rules =
                    StrengthenRecipeParser.parseStageMaterialRules(configuration);
            if (!rules.isEmpty()) {
                materialRules.put(recipeId, rules);
            }
            indexMaterials(recipe);
        } catch (Exception exception) {
            issue("loader.load_failed", Map.of(
                    "type", recipeType(),
                    "file", file.getName(),
                    "error", String.valueOf(exception.getMessage())
            ));
        }
    }

    private void indexMaterials(StrengthenRecipe recipe) {
        if (recipe == null) {
            return;
        }
        indexStageMaterials(recipe.stars().values());
        indexBranchMaterials(recipe.branchTree());
    }

    private void indexBranchMaterials(StrengthenBranchNode node) {
        if (node == null) {
            return;
        }
        indexStageMaterials(node.stages().values());
        for (StrengthenBranchNode child : node.children().values()) {
            indexBranchMaterials(child);
        }
    }

    private void indexStageMaterials(Collection<StrengthenRecipe.StarStage> stages) {
        if (stages == null) {
            return;
        }
        for (StrengthenRecipe.StarStage stage : stages) {
            if (stage == null) {
                continue;
            }
            for (StrengthenRecipe.StarStageMaterial material : stage.materials()) {
                if (material == null || Texts.isBlank(material.materialId())) {
                    continue;
                }
                materialCatalog.putIfAbsent(Texts.lower(material.materialId()), material.materialId());
                if (Texts.isNotBlank(material.countKey())) {
                    materialCatalog.putIfAbsent(Texts.lower(material.countKey()), material.countKey());
                }
                for (String source : material.itemSources()) {
                    if (Texts.isNotBlank(source)) {
                        materialCatalog.putIfAbsent(Texts.lower(source), material.materialId());
                    }
                }
            }
        }
    }

    private String recipeType() {
        return localized("loader.type.recipe", Map.of());
    }

    private void issue(String key, Map<String, ?> replacements) {
        Map<String, ?> safeReplacements = replacements == null ? Map.of() : replacements;
        issues.add(localized(key, safeReplacements));
        MessageAccess messages = plugin.messageService();
        if (messages != null) {
            messages.warning(LogTag.LOADER, key, safeReplacements);
        }
    }

    private String localized(String key, Map<String, ?> replacements) {
        Map<String, ?> safeReplacements = replacements == null ? Map.of() : replacements;
        MessageAccess messages = plugin.messageService();
        if (messages != null) {
            String rendered = messages.message(key, safeReplacements);
            if (!Texts.isBlank(rendered) && !key.equals(rendered.trim())) {
                return rendered;
            }
        }
        String safeKey = Texts.toStringSafe(key);
        int separator = safeKey.lastIndexOf('.');
        String token = (separator < 0 ? safeKey : safeKey.substring(separator + 1)).replace('_', ' ').trim();
        String label = Texts.isBlank(token)
                ? "配置加载问题"
                : Character.toUpperCase(token.charAt(0)) + token.substring(1);
        if (safeReplacements.isEmpty()) {
            return label;
        }
        StringBuilder builder = new StringBuilder(label).append(": ");
        boolean first = true;
        for (Map.Entry<String, ?> entry : safeReplacements.entrySet()) {
            if (!first) {
                builder.append(", ");
            }
            builder.append(entry.getKey()).append('=').append(Texts.toStringSafe(entry.getValue()));
            first = false;
        }
        return builder.toString();
    }
}
