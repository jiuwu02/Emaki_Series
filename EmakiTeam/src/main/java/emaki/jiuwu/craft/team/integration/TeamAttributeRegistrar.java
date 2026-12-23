package emaki.jiuwu.craft.team.integration;

import java.lang.reflect.Constructor;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.team.bonus.BonusService;

public final class TeamAttributeRegistrar {

    private static final String ATTRIBUTE_PLUGIN_NAME = "EmakiAttribute";
    private static final String INTEGRATION_CLASS_NAME =
            "emaki.jiuwu.craft.team.integration.TeamAttributeIntegration";

    private final Plugin owner;
    private final BonusService bonuses;
    private final MessageAccess messages;
    private TeamOptionalAttributeIntegration integration;

    public TeamAttributeRegistrar(Plugin owner, BonusService bonuses, MessageAccess messages) {
        this.owner = owner;
        this.bonuses = bonuses;
        this.messages = messages;
    }

    public void register() {
        if (!Bukkit.getPluginManager().isPluginEnabled(ATTRIBUTE_PLUGIN_NAME)) {
            messages.info(LogTag.INTEGRATION, "console.attribute_unavailable", Map.of());
            return;
        }
        if (integration == null) {
            integration = createIntegration();
        }
        if (integration != null) {
            integration.register();
        }
    }

    public void unregister() {
        if (integration != null) {
            integration.close();
            integration = null;
        }
    }

    private TeamOptionalAttributeIntegration createIntegration() {
        try {
            Class<?> integrationType = Class.forName(
                    INTEGRATION_CLASS_NAME, true, TeamAttributeRegistrar.class.getClassLoader());
            Constructor<?> constructor = integrationType.getConstructor(Plugin.class, BonusService.class);
            Object value = constructor.newInstance(owner, bonuses);
            if (value instanceof TeamOptionalAttributeIntegration created) {
                return created;
            }
            messages.warning(LogTag.INTEGRATION, "console.attribute_integration_invalid", Map.of());
        } catch (ClassNotFoundException | LinkageError exception) {
            messages.info(LogTag.INTEGRATION, "console.attribute_unavailable", Map.of());
        } catch (ReflectiveOperationException | SecurityException exception) {
            messages.warning(LogTag.INTEGRATION, "console.attribute_integration_failed",
                    Map.of("error", String.valueOf(exception.getMessage())));
        }
        return null;
    }
}
