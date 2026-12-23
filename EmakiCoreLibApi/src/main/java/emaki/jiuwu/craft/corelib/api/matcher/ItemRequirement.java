package emaki.jiuwu.craft.corelib.api.matcher;
import emaki.jiuwu.craft.corelib.api.matcher.MatchContext;
import emaki.jiuwu.craft.corelib.api.matcher.MatcherDigest;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import emaki.jiuwu.craft.corelib.api.config.ConfigNodes;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceRef;
import emaki.jiuwu.craft.corelib.api.config.precheck.ConfigPrecheckIssue;
import emaki.jiuwu.craft.corelib.api.config.precheck.ItemRequirementSchemaValidator;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.itemsource.ItemSourceUtil;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import java.util.Map;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import java.util.logging.Level;

public record ItemRequirement(
        @NotNull List<ItemSourceRef> sources,
        @Nullable Matcher matcher,
        @NotNull String identity,
        @NotNull String canonicalIdentity) {

    public static final String KEY_ITEM_SOURCES = "item_sources";
    public static final String KEY_MATCHER = "matcher";

    private static final List<String> IDENTITY_KEYS = List.of("id", "material_id", "requirement_id", "count_key", "slot_id", "audit_id");

    public ItemRequirement {
        sources = sources == null ? List.of() : List.copyOf(sources);
        identity = normalizeIdentity(identity);
        canonicalIdentity = normalizeIdentity(canonicalIdentity);
    }

    public ItemRequirement(@NotNull List<ItemSourceRef> sources,
            @Nullable Matcher matcher,
            @NotNull String identity) {
        this(sources, matcher, identity, identity);
    }

    public static @NotNull ItemRequirement fromConfig(@Nullable Object node) {
        if (node == null) {
            return new ItemRequirement(List.of(), null, "", "");
        }
        String declared = resolveDeclaredIdentity(node);
        List<ConfigPrecheckIssue> issues = ItemRequirementSchemaValidator.validate(
                "corelib", "item_requirement", node, ItemRequirementSchemaValidator.Role.INPUT);
        if (ItemRequirementSchemaValidator.blocking(issues)) {
            for (ConfigPrecheckIssue issue : issues) {
                if (issue.severity().blocking()) {
                    LogTags.send(ComponentMatcherSupport.LOGGER, LogTag.MATCHER, Level.WARNING, "matcher.item_requirement_rejected", Map.of("path", issue.path(), "message", issue.message()));
                }
            }
            return new ItemRequirement(List.of(), null, declared, declared);
        }
        List<ItemSourceRef> sources = parseSources(ConfigNodes.get(node, KEY_ITEM_SOURCES));
        Object matcherNode = ConfigNodes.get(node, KEY_MATCHER);
        Matcher matcher = matcherNode == null ? null : Matcher.fromConfig(matcherNode);
        String derived = sourceIdentity(sources);
        if (Texts.isBlank(derived)) {
            derived = MatcherDigest.of(matcherNode);
        }
        String identity = Texts.isNotBlank(declared) ? declared : derived;
        return new ItemRequirement(sources, matcher, identity, declared);
    }

    public static @NotNull List<ItemSourceRef> parseSources(@Nullable Object node) {
        List<ItemSourceRef> sources = new ArrayList<>();
        for (Object entry : ConfigNodes.asObjectList(node)) {
            ItemSourceRef ref = ItemSourceUtil.parse(entry);
            if (ref != null && !sources.contains(ref)) {
                sources.add(ref);
            }
        }
        return List.copyOf(sources);
    }

    private static @NotNull String resolveDeclaredIdentity(@NotNull Object node) {
        for (String key : IDENTITY_KEYS) {
            String declared = ConfigNodes.string(node, key, null);
            if (Texts.isNotBlank(declared)) {
                return normalizeIdentity(declared);
            }
        }
        return "";
    }

    public boolean hasCanonicalIdentity() {
        return Texts.isNotBlank(canonicalIdentity);
    }

    public boolean hasDerivedIdentity() {
        return !hasCanonicalIdentity() && Texts.isNotBlank(identity);
    }

    public @NotNull String declaredIdentity() {
        return canonicalIdentity;
    }

    public static @NotNull String normalizeIdentity(@Nullable String raw) {
        return Texts.toStringSafe(raw).trim().toLowerCase(Locale.ROOT);
    }

    public static @NotNull String sourceIdentity(@NotNull List<ItemSourceRef> sources) {
        LinkedHashSet<String> shorthands = new LinkedHashSet<>();
        for (ItemSourceRef source : sources) {
            String shorthand = ItemSourceUtil.toShorthand(source);
            if (Texts.isNotBlank(shorthand)) {
                shorthands.add(Texts.lower(shorthand));
            }
        }
        return String.join("+", shorthands);
    }

    public boolean declaresSources() {
        return !sources.isEmpty();
    }

    public boolean declaresMatcher() {
        return matcher != null;
    }

    public boolean empty() {
        return sources.isEmpty() && matcher == null;
    }

    public boolean matchesSource(@Nullable ItemSourceRef candidate) {
        if (sources.isEmpty()) {
            return true;
        }
        for (ItemSourceRef source : sources) {
            if (ItemSourceUtil.matches(source, candidate)) {
                return true;
            }
        }
        return false;
    }

    public boolean test(@Nullable MatchContext context) {
        if (context == null || empty()) {
            return false;
        }
        ItemStack item = context.item();
        if (item == null || item.getType().isAir()) {
            return false;
        }
        if (!matchesSource(context.itemSource())) {
            return false;
        }
        return matcher == null || matcher.test(context);
    }

    public boolean test(@Nullable ItemStack item, @Nullable ItemSourceRef itemSource, @Nullable Player player) {
        return test(MatchContext.of(item, itemSource, player));
    }
}
