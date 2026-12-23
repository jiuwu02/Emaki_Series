package emaki.jiuwu.craft.codex.config;

import emaki.jiuwu.craft.corelib.api.config.BaseAppConfig;
import emaki.jiuwu.craft.corelib.api.script.host.ScriptHostSettings;

public final class AppConfig extends BaseAppConfig {

    public static final String CURRENT_VERSION = "1.0.14";

    private final boolean releaseDefaultData;

    private final boolean advancementEnabled;
    private final boolean announceDefault;
    private final boolean removeOnDisable;
    private final boolean packetCoordinates;
    private final boolean advancementTriggersEnabled;

    private final boolean opBypass;

    private final ScriptHostSettings scripts;
    private final String storageBackend;

    public AppConfig(String language,
            String configVersion,
            boolean releaseDefaultData,
            boolean advancementEnabled,
            boolean announceDefault,
            boolean removeOnDisable,
            boolean packetCoordinates,
            boolean advancementTriggersEnabled,
            boolean opBypass,
            ScriptHostSettings scripts,
            String storageBackend) {
        super(language, configVersion, CURRENT_VERSION);
        this.releaseDefaultData = releaseDefaultData;
        this.advancementEnabled = advancementEnabled;
        this.announceDefault = announceDefault;
        this.removeOnDisable = removeOnDisable;
        this.packetCoordinates = packetCoordinates;
        this.advancementTriggersEnabled = advancementTriggersEnabled;
        this.opBypass = opBypass;
        this.scripts = scripts;
        this.storageBackend = storageBackend;
    }

    public static AppConfig defaults() {
        return new AppConfig(
                "zh_CN",
                CURRENT_VERSION,
                true,
                true,
                false,
                true,
                true,
                true,
                false,
                ScriptHostSettings.defaults(),
                "file"
        );
    }

    public boolean releaseDefaultData() {
        return releaseDefaultData;
    }

    public boolean advancementEnabled() {
        return advancementEnabled;
    }

    public boolean announceDefault() {
        return announceDefault;
    }

    public boolean removeOnDisable() {
        return removeOnDisable;
    }

    public boolean packetCoordinates() {
        return packetCoordinates;
    }

    public boolean advancementTriggersEnabled() {
        return advancementTriggersEnabled;
    }

    public boolean opBypass() {
        return opBypass;
    }

    public ScriptHostSettings scripts() {
        return scripts;
    }

    public String storageBackend() {
        return storageBackend;
    }

    public boolean databaseBackend() {
        return "database".equalsIgnoreCase(storageBackend);
    }
}
