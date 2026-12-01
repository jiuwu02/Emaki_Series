package emaki.jiuwu.craft.team.integration;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import io.lumine.mythic.bukkit.events.MythicReloadCompleteEvent;
import io.lumine.mythic.bukkit.events.MythicReloadEvent;
import io.lumine.mythic.bukkit.events.MythicReloadedEvent;

final class MythicReloadListener implements Listener {

    private final TeamIntegrations integrations;

    MythicReloadListener(TeamIntegrations integrations) {
        this.integrations = integrations;
    }

    @EventHandler
    public void onMythicReload(MythicReloadEvent event) {
        integrations.onMythicReload();
    }

    @EventHandler
    public void onMythicReloaded(MythicReloadedEvent event) {
        integrations.onMythicReload();
    }

    @EventHandler
    public void onMythicReloadComplete(MythicReloadCompleteEvent event) {
        integrations.onMythicReload();
    }
}
