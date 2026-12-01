package emaki.jiuwu.craft.team.integration;

import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.plugin.AbstractConfigurableEmakiPlugin;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.team.config.AppConfig;

public final class TeamIntegrations {

    private final Plugin owner;
    private final MessageService messages;
    private final TeamCoreLibRegistrar coreLibRegistrar;
    private Listener targeterLoadListener;
    private Listener mythicReloadListener;
    private boolean mythicMissingLogged;
    private boolean closed;

    public TeamIntegrations(Plugin owner, MessageService messages) {
        this.owner = owner;
        this.messages = messages;
        this.coreLibRegistrar = new TeamCoreLibRegistrar(owner, messages);
    }

    public void registerAll() {
        closed = false;
        registerMythic();
        coreLibRegistrar.register();
        coreLibRegistrar.hookRebuild();
    }

    public void close() {
        closed = true;
        if (targeterLoadListener != null) {
            HandlerList.unregisterAll(targeterLoadListener);
            targeterLoadListener = null;
        }
        if (mythicReloadListener != null) {
            HandlerList.unregisterAll(mythicReloadListener);
            mythicReloadListener = null;
        }
        coreLibRegistrar.close();
    }

    public void onMythicReload() {
        if (closed || !Bukkit.getPluginManager().isPluginEnabled("MythicMobs")) {
            return;
        }
        armMythicListeners();
    }

    private void registerMythic() {
        if (!Bukkit.getPluginManager().isPluginEnabled("MythicMobs")) {
            if (!mythicMissingLogged) {
                mythicMissingLogged = true;
                messages.warning(null, "console.mythic_missing", Map.of());
            }
            return;
        }
        armMythicListeners();
    }

    private void armMythicListeners() {
        if (targeterLoadListener != null) {
            HandlerList.unregisterAll(targeterLoadListener);
        }
        if (mythicReloadListener != null) {
            HandlerList.unregisterAll(mythicReloadListener);
        }
        targeterLoadListener = new TeamTargeterLoadListener(this::targeterSection);
        mythicReloadListener = new MythicReloadListener(this);
        Bukkit.getPluginManager().registerEvents(targeterLoadListener, owner);
        Bukkit.getPluginManager().registerEvents(mythicReloadListener, owner);
    }

    private AppConfig.MythicTargeterSection targeterSection() {
        return currentConfig().integration().mythicTargeter();
    }

    private AppConfig currentConfig() {
        if (owner instanceof AbstractConfigurableEmakiPlugin<?> configurable) {
            Object current = configurable.appConfig();
            if (current instanceof AppConfig appConfig) {
                return appConfig;
            }
        }
        return AppConfig.defaults();
    }
}
