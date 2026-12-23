package emaki.jiuwu.craft.team.integration;

import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.plugin.AbstractConfigurableEmakiPlugin;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.team.bonus.BonusService;
import emaki.jiuwu.craft.team.config.AppConfig;

public final class TeamIntegrations {

    private final Plugin owner;
    private final MessageAccess messages;
    private final BonusService bonuses;
    private final TeamCoreLibRegistrar coreLibRegistrar;
    private Listener targeterLoadListener;
    private Listener mythicReloadListener;
    private Listener mobsLootListener;
    private Listener conditionLoadListener;
    private boolean mythicMissingLogged;
    private boolean closed;

    public TeamIntegrations(Plugin owner, MessageAccess messages, BonusService bonuses) {
        this.owner = owner;
        this.messages = messages;
        this.bonuses = bonuses;
        this.coreLibRegistrar = new TeamCoreLibRegistrar(owner, messages);
    }

    public void registerAll() {
        closed = false;
        registerMythic();
        registerEmakiMobs();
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
        if (mobsLootListener != null) {
            HandlerList.unregisterAll(mobsLootListener);
            mobsLootListener = null;
        }
        if (conditionLoadListener != null) {
            HandlerList.unregisterAll(conditionLoadListener);
            conditionLoadListener = null;
        }
        coreLibRegistrar.close();
    }

    private void registerEmakiMobs() {
        if (!Bukkit.getPluginManager().isPluginEnabled("EmakiMobs")) {
            return;
        }
        mobsLootListener = new EmakiMobsLootListener(bonuses);
        Bukkit.getPluginManager().registerEvents(mobsLootListener, owner);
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
                messages.warning(LogTag.INTEGRATION, "console.mythic_missing", Map.of());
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
        if (conditionLoadListener != null) {
            HandlerList.unregisterAll(conditionLoadListener);
        }
        targeterLoadListener = new TeamTargeterLoadListener(this::targeterSection);
        mythicReloadListener = new MythicReloadListener(this);
        conditionLoadListener = new TeamConditionLoadListener();
        Bukkit.getPluginManager().registerEvents(targeterLoadListener, owner);
        Bukkit.getPluginManager().registerEvents(mythicReloadListener, owner);
        Bukkit.getPluginManager().registerEvents(conditionLoadListener, owner);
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
