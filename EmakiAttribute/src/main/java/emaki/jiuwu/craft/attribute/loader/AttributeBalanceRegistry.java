package emaki.jiuwu.craft.attribute.loader;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import emaki.jiuwu.craft.attribute.EmakiAttributePlugin;
import emaki.jiuwu.craft.attribute.model.AttributeDefinition;
import emaki.jiuwu.craft.attribute.model.AttributeSemanticDefinition;
import emaki.jiuwu.craft.attribute.model.AttributeValueKind;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.config.ConfigNodes;
import emaki.jiuwu.craft.corelib.api.math.Numbers;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.api.yaml.MapYamlSection;
import emaki.jiuwu.craft.corelib.api.log.LogTag;

public final class AttributeBalanceRegistry {

    private final EmakiAttributePlugin plugin;
    private final AttributeRegistry attributeRegistry;
    private final Map<String, AttributeSemanticDefinition> semantics = new LinkedHashMap<>();
    private final Map<String, Double> scores = new LinkedHashMap<>();
    private YamlSection configuration = new MapYamlSection();

    public AttributeBalanceRegistry(EmakiAttributePlugin plugin, AttributeRegistry attributeRegistry) {
        this.plugin = plugin;
        this.attributeRegistry = attributeRegistry;
    }

    public synchronized int load() {
        semantics.clear();
        scores.clear();
        File file = plugin.dataPath("attribute_balance.yml").toFile();
        MessageAccess messages = plugin.messageService();
        try {
            if (plugin.configModel().releaseDefaultData()) {
                YamlFiles.copyResourceIfMissing(plugin, "attribute_balance.yml", file);
            }
            configuration = file.isFile() ? YamlFiles.load(file) : new MapYamlSection();
        } catch (IOException exception) {
            messages.warning(LogTag.LOADER, "loader.bundled_resource_sync_failed", Map.of(
                    "path", file.getPath(),
                    "error", String.valueOf(exception.getMessage())
            ));
            configuration = file.isFile() ? YamlFiles.load(file) : new MapYamlSection();
        }
        if (plugin.configModel().releaseDefaultData() && !file.exists()) {
            messages.warning(LogTag.LOADER, "loader.bundled_resource_missing", Map.of(
                    "type", typeName(),
                    "path", file.getPath(),
                    "resource", "attribute_balance.yml"
            ));
        }
        validateSchema(configuration, file);
        parseSemantics(configuration.get("attributes"));
        parseScores(configuration.get("scores"));
        applyFallbacks();
        return semantics.size();
    }

    public synchronized AttributeSemanticDefinition semantic(String id) {
        if (Texts.isBlank(id)) {
            return null;
        }
        return semantics.get(Texts.normalizeId(id));
    }

    public synchronized double scoreOf(String id, double fallback) {
        if (Texts.isBlank(id)) {
            return fallback;
        }
        Double score = scores.get(Texts.normalizeId(id));
        return score == null ? fallback : score;
    }

    public synchronized Map<String, AttributeSemanticDefinition> semantics() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(semantics));
    }

    public synchronized Map<String, Double> scores() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(scores));
    }

    public synchronized YamlSection configuration() {
        return configuration;
    }

    public boolean validateCandidate(YamlSection candidate, File file) {
        if (candidate == null || file == null) {
            return false;
        }
        validateSchema(candidate, file);
        if (!entrySection(candidate.get("attributes")) || !entrySection(candidate.get("scores"))) {
            return false;
        }
        if (!numericEntries(candidate.get("scores"))) {
            return false;
        }
        parseSemantics(candidate.get("attributes"));
        parseScores(candidate.get("scores"));
        return true;
    }

    private static boolean entrySection(Object raw) {
        return raw == null || raw instanceof Map<?, ?> || raw instanceof YamlSection;
    }

    private static boolean numericEntries(Object raw) {
        for (Map.Entry<String, Object> entry : ConfigNodes.entries(raw).entrySet()) {
            if (Numbers.tryParseDouble(entry.getValue(), null) == null) {
                return false;
            }
        }
        return true;
    }

    private void validateSchema(YamlSection configuration, File file) {
        if (configuration == null) {
            return;
        }
        validateSection(file, configuration.get("attributes"), "attributes");
        validateSection(file, configuration.get("scores"), "scores");
    }

    private void parseSemantics(Object raw) {
        for (Map.Entry<String, Object> entry : ConfigNodes.entries(raw).entrySet()) {
            String id = Texts.normalizeId(entry.getKey());
            if (Texts.isBlank(id)) {
                continue;
            }
            Object semanticRaw = entry.getValue();
            String group = ConfigNodes.string(semanticRaw, "group", inferGroup(id));
            String role = ConfigNodes.string(semanticRaw, "role", inferRole(id));
            String summary = firstNonBlank(
                    ConfigNodes.string(semanticRaw, "summary", null),
                    ConfigNodes.string(semanticRaw, "description", null)
            );
            double score = Numbers.tryParseDouble(ConfigNodes.get(semanticRaw, "score"), 1D);
            AttributeSemanticDefinition definition = new AttributeSemanticDefinition(id, group, role, summary, score);
            semantics.put(id, definition);
            scores.putIfAbsent(id, definition.score());
        }
    }

    private void parseScores(Object raw) {
        for (Map.Entry<String, Object> entry : ConfigNodes.entries(raw).entrySet()) {
            String id = Texts.normalizeId(entry.getKey());
            if (Texts.isBlank(id)) {
                continue;
            }
            Double score = Numbers.tryParseDouble(entry.getValue(), null);
            if (score != null) {
                scores.put(id, score);
            }
        }
    }

    private void validateSection(File file, Object raw, String field) {
        if (raw == null || raw instanceof Map<?, ?> || raw instanceof YamlSection) {
            return;
        }
        MessageAccess messages = plugin.messageService();
        messages.warning(LogTag.LOADER, "loader.schema_invalid_section", Map.of(
                "type", typeName(),
                "file", file.getName(),
                "field", field
        ));
    }

    private void applyFallbacks() {
        if (attributeRegistry == null || attributeRegistry.all().isEmpty()) {
            return;
        }
        for (AttributeDefinition definition : attributeRegistry.all().values()) {
            if (definition == null) {
                continue;
            }
            String id = definition.id();
            AttributeSemanticDefinition semantic = semantics.get(id);
            double score = scores.containsKey(id)
                    ? scores.get(id)
                    : (semantic != null ? semantic.score() : definition.attributePower());
            scores.put(id, score);
            if (semantic == null) {
                semantics.put(
                        id,
                        new AttributeSemanticDefinition(
                                id,
                                inferGroup(definition),
                                inferRole(definition),
                                firstNonBlank(definition.description(), definition.displayName()),
                                score
                        )
                );
            } else if (Double.compare(semantic.score(), score) != 0) {
                semantics.put(id, new AttributeSemanticDefinition(id, semantic.group(), semantic.role(), semantic.summary(), score));
            }
        }
    }

    private String typeName() {
        MessageAccess messages = plugin.messageService();
        if (messages == null) {
            return "属性战力分数";
        }
        return messages.message("label.attribute_balance");
    }

    private String inferGroup(String id) {
        AttributeDefinition definition = attributeRegistry == null ? null : attributeRegistry.resolve(id);
        if (definition == null) {
            return "utility.generic";
        }
        return inferGroup(definition);
    }

    private String inferGroup(AttributeDefinition definition) {
        if (definition == null) {
            return "utility.generic";
        }
        String targetId = Texts.normalizeId(definition.targetId());
        String category = switch (definition.targetType()) {
            case DAMAGE ->
                "offense";
            case RESOURCE ->
                "resource";
            case GENERIC, VANILLA ->
                "utility";
        };
        String domain = Texts.isBlank(targetId) ? definition.valueKind().name().toLowerCase(Locale.ROOT) : targetId;
        return category + "." + domain;
    }

    private String inferRole(String id) {
        AttributeDefinition definition = attributeRegistry == null ? null : attributeRegistry.resolve(id);
        if (definition == null) {
            return "utility";
        }
        return inferRole(definition);
    }

    private String inferRole(AttributeDefinition definition) {
        if (definition == null) {
            return "utility";
        }
        AttributeValueKind kind = definition.valueKind();
        return switch (kind) {
            case FLAT ->
                "flat";
            case PERCENT ->
                "percent";
            case CHANCE ->
                "chance";
            case REGEN ->
                "regen";
            case RESOURCE ->
                "resource";
            case DERIVED ->
                "derived";
        };
    }

    private static String firstNonBlank(String left, String right) {
        return Texts.isBlank(left) ? right : left;
    }
}
