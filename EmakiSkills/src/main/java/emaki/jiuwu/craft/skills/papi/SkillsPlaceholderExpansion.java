package emaki.jiuwu.craft.skills.papi;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.math.Numbers;
import emaki.jiuwu.craft.corelib.api.placeholder.AbstractEmakiPlaceholderExpansion;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.skills.EmakiSkillsPlugin;
import emaki.jiuwu.craft.skills.loader.LocalResourceDefinitionLoader;
import emaki.jiuwu.craft.skills.model.LocalResourceDefinition;
import emaki.jiuwu.craft.skills.model.PlayerCastTimingState;
import emaki.jiuwu.craft.skills.model.PlayerLocalResourceState;
import emaki.jiuwu.craft.skills.model.PlayerSkillLevelState;
import emaki.jiuwu.craft.skills.model.PlayerSkillProfile;
import emaki.jiuwu.craft.skills.model.SkillDefinition;
import emaki.jiuwu.craft.skills.model.SkillSlotBinding;
import emaki.jiuwu.craft.skills.service.PlayerSkillDataStore;
import emaki.jiuwu.craft.skills.service.SkillLevelService;
import emaki.jiuwu.craft.skills.service.SkillRegistryService;

public final class SkillsPlaceholderExpansion extends AbstractEmakiPlaceholderExpansion {

    private final PlayerSkillDataStore dataStore;
    private final SkillRegistryService registryService;
    private final LocalResourceDefinitionLoader resourceLoader;
    private final SkillLevelService levelService;

    public SkillsPlaceholderExpansion(EmakiSkillsPlugin plugin,
            PlayerSkillDataStore dataStore,
            SkillRegistryService registryService,
            LocalResourceDefinitionLoader resourceLoader,
            SkillLevelService levelService) {
        super(plugin);
        this.dataStore = dataStore;
        this.registryService = registryService;
        this.resourceLoader = resourceLoader;
        this.levelService = levelService;
    }

    @Override
    public String getIdentifier() {
        return "emakiskills";
    }

    @Override
    public String onPlaceholderRequest(Player player, String params) {
        if (player == null || Texts.isBlank(params)) {
            return "";
        }
        String normalized = params.trim().toLowerCase(Locale.ROOT);
        PlayerSkillProfile profile = dataStore.get(player);
        if (profile == null) {
            return "";
        }

        if ("cast_mode".equals(normalized)) {
            return String.valueOf(profile.castModeEnabled());
        }

        if ("global_cooldown".equals(normalized)) {
            PlayerCastTimingState timing = profile.timingState();
            double remaining = Math.max(0, (timing.globalCooldownUntil() - System.currentTimeMillis())) / 1000.0;
            return Numbers.formatNumber(remaining, "0.#");
        }

        if ("unlocked_count".equals(normalized)) {
            return String.valueOf(countUnlocked(profile));
        }

        if ("slot_count".equals(normalized)) {
            return String.valueOf(profile.bindings().size());
        }

        if ("level_total".equals(normalized)) {
            return String.valueOf(totalLevels(player));
        }

        if (normalized.startsWith("level_")) {
            return skillLevelPlaceholder(player, normalized.substring("level_".length()));
        }

        if (normalized.startsWith("slot_")) {
            return slotPlaceholder(profile, normalized.substring("slot_".length()));
        }

        if (normalized.startsWith("cooldown_")) {
            String skillId = normalized.substring("cooldown_".length());
            PlayerCastTimingState timing = profile.timingState();
            Long until = timing.skillCooldownUntilBySkillId().get(skillId);
            double remaining = until == null ? 0.0 : Math.max(0, (until - System.currentTimeMillis())) / 1000.0;
            return Numbers.formatNumber(remaining, "0.#");
        }

        if (normalized.startsWith("resource_")) {
            return resourcePlaceholder(profile, normalized.substring("resource_".length()));
        }

        return "";
    }

    private String skillLevelPlaceholder(Player player, String rawSkillId) {
        SkillDefinition definition = registryService.getDefinition(rawSkillId);
        if (definition == null || levelService == null) {
            return "";
        }
        return String.valueOf(levelService.currentLevel(player, definition));
    }

    private String slotPlaceholder(PlayerSkillProfile profile, String remainder) {
        int underscoreIndex = remainder.indexOf('_');
        if (underscoreIndex < 0) {
            return "";
        }
        String slotStr = remainder.substring(0, underscoreIndex);
        String field = remainder.substring(underscoreIndex + 1);

        int slotIndex;
        try {
            slotIndex = Integer.parseInt(slotStr);
        } catch (NumberFormatException ignored) {
            return "";
        }

        List<SkillSlotBinding> bindings = profile.bindings();
        if (slotIndex < 0 || slotIndex >= bindings.size()) {
            return "";
        }
        SkillSlotBinding binding = bindings.get(slotIndex);

        return switch (field) {
            case "skill" -> binding.isEmpty() ? "" : (binding.skillId() != null ? binding.skillId() : "");
            case "name" -> {
                if (binding.isEmpty() || Texts.isBlank(binding.skillId())) {
                    yield "";
                }
                SkillDefinition def = registryService.getDefinition(binding.skillId());
                yield def != null ? def.displayName() : "";
            }
            case "trigger" -> binding.isEmpty() ? "" : (binding.triggerId() != null ? binding.triggerId() : "");
            case "empty" -> String.valueOf(binding.isEmpty());
            default -> "";
        };
    }

    private String resourcePlaceholder(PlayerSkillProfile profile, String remainder) {
        int lastUnderscore = remainder.lastIndexOf('_');
        if (lastUnderscore < 0) {
            return "";
        }
        String field = remainder.substring(lastUnderscore + 1);
        String resourceId = remainder.substring(0, lastUnderscore);

        if (Texts.isBlank(resourceId)) {
            return "";
        }

        return switch (field) {
            case "current" -> {
                PlayerLocalResourceState state = profile.localResources().get(resourceId);
                yield Numbers.formatNumber(state != null ? state.currentValue() : 0.0, "0.##");
            }
            case "max" -> {
                Map<String, LocalResourceDefinition> defs = resourceLoader.all();
                LocalResourceDefinition def = defs.get(resourceId);
                yield def != null ? Numbers.formatNumber(def.max(), "0.##") : "0";
            }
            case "percent" -> {
                PlayerLocalResourceState state = profile.localResources().get(resourceId);
                Map<String, LocalResourceDefinition> defs = resourceLoader.all();
                LocalResourceDefinition def = defs.get(resourceId);
                if (state == null || def == null || def.max() <= 0.0) {
                    yield "0";
                }
                double percent = (state.currentValue() / def.max()) * 100.0;
                yield Numbers.formatNumber(percent, "0.##");
            }
            default -> "";
        };
    }

    private int countUnlocked(PlayerSkillProfile profile) {
        Set<String> unlocked = new HashSet<>();
        for (SkillSlotBinding binding : profile.bindings()) {
            if (!binding.isEmpty() && !Texts.isBlank(binding.skillId())) {
                unlocked.add(binding.skillId());
            }
        }
        for (Map.Entry<String, PlayerSkillLevelState> entry : profile.skillLevels().entrySet()) {
            unlocked.add(entry.getKey());
        }
        return unlocked.size();
    }

    private int totalLevels(Player player) {
        int total = 0;
        for (SkillDefinition definition : registryService.allDefinitions().values()) {
            if (definition == null || definition.id().isBlank() || levelService == null) {
                continue;
            }
            total += levelService.currentLevel(player, definition);
        }
        return total;
    }
}
