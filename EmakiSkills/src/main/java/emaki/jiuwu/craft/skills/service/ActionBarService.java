package emaki.jiuwu.craft.skills.service;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import net.kyori.adventure.text.Component;

import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.skills.config.AppConfig;
import emaki.jiuwu.craft.skills.model.PlayerCastTimingState;
import emaki.jiuwu.craft.skills.model.PlayerSkillProfile;
import emaki.jiuwu.craft.skills.model.SkillDefinition;
import emaki.jiuwu.craft.skills.model.SkillSlotBinding;
import emaki.jiuwu.craft.skills.trigger.SkillTriggerView;
import emaki.jiuwu.craft.skills.log.SkillsLogTag;

public final class ActionBarService {

    private final JavaPlugin plugin;
    private final PlayerSkillDataStore dataStore;
    private final CastModeService castModeService;
    private final Supplier<AppConfig> configSupplier;
    private final SkillTriggerView triggerView;
    private final Supplier<Map<String, SkillDefinition>> skillDefsSupplier;
    private final MessageService messageService;
    private final EmakiScheduling scheduling;
    private final AtomicLong refreshGeneration = new AtomicLong();
    private final Map<UUID, CachedActionBar> parsedActionBars = new ConcurrentHashMap<>();
    private TaskToken refreshTask;

    public ActionBarService(JavaPlugin plugin,
            PlayerSkillDataStore dataStore,
            CastModeService castModeService,
            Supplier<AppConfig> configSupplier,
            SkillTriggerView triggerView,
            Supplier<Map<String, SkillDefinition>> skillDefsSupplier,
            MessageService messageService,
            EmakiScheduling scheduling) {
        this.plugin = plugin;
        this.dataStore = dataStore;
        this.castModeService = castModeService;
        this.configSupplier = configSupplier;
        this.triggerView = triggerView;
        this.skillDefsSupplier = skillDefsSupplier;
        this.messageService = messageService;
        this.scheduling = scheduling;
    }

    public void startRefreshTask() {
        stopRefreshTask();
        AppConfig config = configSupplier.get();
        if (config == null || !config.actionBar().enabled()) {
            return;
        }
        int interval = config.actionBar().refreshIntervalTicks();
        long generation = refreshGeneration.incrementAndGet();
        refreshTask = scheduling.runGlobalTimer(plugin, () -> refreshAll(generation), interval, interval);
    }

    public void stopRefreshTask() {
        refreshGeneration.incrementAndGet();
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
    }

    public void refreshPlayer(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (!castModeService.isCastModeEnabled(player)) {
            return;
        }
        String text = buildActionBarText(player);
        if (text == null || text.isBlank()) {
            return;
        }
        boolean defaultNoItalic = MiniMessages.defaultNoItalic();
        UUID playerId = player.getUniqueId();
        CachedActionBar cached = parsedActionBars.get(playerId);
        Component component;
        if (cached != null && cached.text().equals(text)
                && cached.defaultNoItalic() == defaultNoItalic) {
            component = cached.component();
        } else {
            component = MiniMessages.parse(text);
            parsedActionBars.put(playerId, new CachedActionBar(text, defaultNoItalic, component));
        }
        player.sendActionBar(component);
    }

    public void clearPlayer(Player player) {
        if (player != null) {
            parsedActionBars.remove(player.getUniqueId());
        }
    }

    public void refreshAll() {
        refreshAll(refreshGeneration.get());
    }

    private void refreshAll(long generation) {
        if (refreshGeneration.get() != generation) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            try {
                scheduling.runForEntity(plugin, player, () -> {
                    if (refreshGeneration.get() != generation) {
                        return;
                    }
                    try {
                        refreshPlayer(player);
                    } catch (Exception exception) {
                        messageService.warning(SkillsLogTag.ACTIONBAR, "console.actionbar_refresh_failed", Map.of(
                                "player", player.getName(),
                                "error", Texts.toStringSafe(exception.getMessage())));
                    }
                }, () -> { });
            } catch (Throwable throwable) {
                messageService.warning(SkillsLogTag.ACTIONBAR, "console.actionbar_schedule_failed", Map.of(
                        "player", player.getName(),
                        "error", Texts.toStringSafe(throwable.getMessage())));
            }
        }
    }

    public String buildActionBarText(Player player) {
        if (player == null) {
            return "";
        }
        AppConfig config = configSupplier.get();
        if (config == null) {
            return "";
        }
        if (!castModeService.isCastModeEnabled(player)) {
            return config.actionBar().templateIdle();
        }

        PlayerSkillProfile profile = dataStore.get(player);
        if (profile == null) {
            return config.actionBar().templateIdle();
        }

        String template = config.actionBar().templateCastMode();
        Map<String, SkillDefinition> defs = skillDefsSupplier.get();

        StringBuilder slotDisplay = new StringBuilder();
        for (int i = 0; i < profile.bindings().size(); i++) {
            SkillSlotBinding binding = profile.getBinding(i);
            if (i > 0) {
                slotDisplay.append(" ");
            }
            if (binding == null || binding.isEmpty()) {
                slotDisplay.append(messageService.message("gui.slot_empty_short"));
            } else {
                slotDisplay.append(resolveSkillName(binding.skillId(), defs))
                        .append(resolveTriggerName(binding.triggerId()));
            }

            String percentSlotPlaceholder = "%slot_" + (i + 1) + "%";
            if (template.contains(percentSlotPlaceholder)) {
                template = template.replace(percentSlotPlaceholder, slotText(binding, defs));
            }
        }

        template = template.replace("%slot_display%", slotDisplay.toString());

        PlayerCastTimingState timing = profile.timingState();
        long remaining = timing.forcedGlobalCastDelayUntil() - System.currentTimeMillis();
        String delayText = remaining > 0
                ? String.format(Locale.ROOT, "%.1fs", remaining / 1000.0)
                : "0s";
        template = template.replace("%forced_delay%", delayText);

        return template;
    }

    private String slotText(SkillSlotBinding binding, Map<String, SkillDefinition> defs) {
        if (binding == null || binding.isEmpty()) {
            return messageService.message("gui.slot_empty_short");
        }
        return resolveSkillName(binding.skillId(), defs) + resolveTriggerName(binding.triggerId());
    }

    private String resolveTriggerName(String triggerId) {
        return triggerId == null || triggerId.isBlank()
                ? messageService.message("gui.trigger_unbound_short")
                : triggerView.displayName(triggerId);
    }

    private String resolveSkillName(String skillId, Map<String, SkillDefinition> defs) {
        if (skillId == null || defs == null) {
            return "???";
        }
        SkillDefinition def = defs.get(skillId);
        return def != null ? def.displayName() : skillId;
    }

    private record CachedActionBar(String text, boolean defaultNoItalic, Component component) {
    }
}
