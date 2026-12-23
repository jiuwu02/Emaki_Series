package emaki.jiuwu.craft.skills.config;

import java.util.LinkedHashMap;
import java.util.Map;

import emaki.jiuwu.craft.corelib.api.config.BaseAppConfig;

public final class AppConfig extends BaseAppConfig {

    public static final String CURRENT_VERSION = "2.5.11";

    private final boolean releaseDefaultData;
    private final int defaultSlotCount;
    private final SkillSourceSettings skillSources;
    private final CastModeSettings castMode;
    private final CastTimingSettings castTiming;
    private final ActionBarSettings actionBar;
    private final Map<String, Integer> skillTagEquipLimits;
    private final ScriptEngineSettings scriptEngine;
    private final ScriptSettings scripts;
    private final String storageBackend;

    public AppConfig(String language,
            String configVersion,
            boolean releaseDefaultData,
            int defaultSlotCount,
            SkillSourceSettings skillSources,
            CastModeSettings castMode,
            CastTimingSettings castTiming,
            ActionBarSettings actionBar,
            Map<String, Integer> skillTagEquipLimits,
            ScriptEngineSettings scriptEngine,
            ScriptSettings scripts,
            String storageBackend) {
        super(language, configVersion, CURRENT_VERSION);
        this.releaseDefaultData = releaseDefaultData;
        this.defaultSlotCount = Math.max(1, defaultSlotCount);
        this.skillSources = skillSources == null ? SkillSourceSettings.defaults() : skillSources;
        this.castMode = castMode == null ? CastModeSettings.defaults() : castMode;
        this.castTiming = castTiming == null ? CastTimingSettings.defaults() : castTiming;
        this.actionBar = actionBar == null ? ActionBarSettings.defaults() : actionBar;
        this.skillTagEquipLimits = skillTagEquipLimits == null ? Map.of() : Map.copyOf(new LinkedHashMap<>(skillTagEquipLimits));
        this.scriptEngine = scriptEngine == null ? ScriptEngineSettings.defaults() : scriptEngine;
        this.scripts = scripts == null ? ScriptSettings.defaults() : scripts;
        this.storageBackend = storageBackend;
    }

    public static AppConfig defaults() {
        return new AppConfig(
                "zh_CN",
                CURRENT_VERSION,
                true,
                3,
                SkillSourceSettings.defaults(),
                CastModeSettings.defaults(),
                CastTimingSettings.defaults(),
                ActionBarSettings.defaults(),
                Map.of(),
                ScriptEngineSettings.defaults(),
                ScriptSettings.defaults(),
                "file"
        );
    }

    public boolean releaseDefaultData() {
        return releaseDefaultData;
    }

    public int defaultSlotCount() {
        return defaultSlotCount;
    }

    public SkillSourceSettings skillSources() {
        return skillSources;
    }

    public CastModeSettings castMode() {
        return castMode;
    }

    public CastTimingSettings castTiming() {
        return castTiming;
    }

    public ActionBarSettings actionBar() {
        return actionBar;
    }

    public Map<String, Integer> skillTagEquipLimits() {
        return skillTagEquipLimits;
    }

    public ScriptEngineSettings scriptEngine() {
        return scriptEngine;
    }

    public ScriptSettings scripts() {
        return scripts;
    }

    public String storageBackend() {
        return storageBackend;
    }

    public boolean databaseBackend() {
        return "database".equalsIgnoreCase(storageBackend);
    }

    public record SkillSourceSettings(boolean readLoreSkills,
            boolean readPdcSkills,
            boolean requireLorePdcMatch) {

        public static SkillSourceSettings defaults() {
            return new SkillSourceSettings(true, true, false);
        }
    }

    public record CastModeSettings(String entryKey, boolean enabled, boolean restoreLastStateOnJoin) {

        public CastModeSettings {
            entryKey = "f";
        }

        public static CastModeSettings defaults() {
            return new CastModeSettings("f", true, true);
        }
    }

    public record CastTimingSettings(long forcedGlobalCastDelayTicks) {

        public CastTimingSettings {
            forcedGlobalCastDelayTicks = Math.max(0L, forcedGlobalCastDelayTicks);
        }

        public static CastTimingSettings defaults() {
            return new CastTimingSettings(0L);
        }
    }

    public record ActionBarSettings(boolean enabled,
            int refreshIntervalTicks,
            String templateCastMode,
            String templateIdle) {

        public ActionBarSettings {
            refreshIntervalTicks = Math.max(1, refreshIntervalTicks);
            templateCastMode = templateCastMode == null || templateCastMode.isBlank()
                    ? "&a施法模式 &7| %slot_display%" : templateCastMode;
            templateIdle = templateIdle == null || templateIdle.isBlank()
                    ? "&7空闲" : templateIdle;
        }

        public static ActionBarSettings defaults() {
            return new ActionBarSettings(true, 10,
                    "&a施法模式 &7| %slot_display%",
                    "&7空闲");
        }
    }

    public record ScriptSettings(boolean enabled, long timeoutMs) {

        private static final long DEFAULT_TIMEOUT_MS = 5000L;

        public ScriptSettings {
            if (timeoutMs <= 0L) {
                timeoutMs = DEFAULT_TIMEOUT_MS;
            }
        }

        public static ScriptSettings defaults() {
            return new ScriptSettings(true, DEFAULT_TIMEOUT_MS);
        }
    }

    public record ScriptEngineSettings(boolean enabled,
            String defaultMode,
            boolean stopOnFailure,
            int maxLinesPerPhase,
            int maxTargetsPerAction,
            boolean debug) {

        public ScriptEngineSettings {
            defaultMode = defaultMode == null || defaultMode.isBlank() ? "native" : defaultMode;
            maxLinesPerPhase = Math.max(1, maxLinesPerPhase);
            maxTargetsPerAction = Math.max(1, maxTargetsPerAction);
        }

        public static ScriptEngineSettings defaults() {
            return new ScriptEngineSettings(true, "native", true, 64, 16, false);
        }
    }
}
