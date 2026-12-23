package emaki.jiuwu.craft.cooking.service.display;

import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.cooking.service.CookingSettingsService;
import emaki.jiuwu.craft.corelib.api.display.DisplayRuntimeSettings;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;

public final class CookingTextDisplayServiceFactory {

    private CookingTextDisplayServiceFactory() {
    }

    public static CookingTextDisplayService create(JavaPlugin plugin,
            CookingSettingsService settingsService,
            EmakiScheduling scheduling) {
        DisplayRuntimeSettings settings = DisplayRuntimeSettings.of(
                settingsService.displayEntitiesViewDistanceBlocks(),
                settingsService.displayEntitiesRefreshIntervalTicks());
        return new CookingTextDisplayService(EmakiCoreLibApi.createTextDisplayService(
                plugin,
                settingsService.displayEntitiesBackend(),
                settings,
                scheduling));
    }
}
