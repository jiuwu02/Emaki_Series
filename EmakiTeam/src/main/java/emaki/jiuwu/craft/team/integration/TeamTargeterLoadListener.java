package emaki.jiuwu.craft.team.integration;

import java.util.function.Supplier;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import emaki.jiuwu.craft.team.config.AppConfig;
import io.lumine.mythic.bukkit.events.MythicTargeterLoadEvent;

final class TeamTargeterLoadListener implements Listener {

    private final Supplier<AppConfig.MythicTargeterSection> config;

    TeamTargeterLoadListener(Supplier<AppConfig.MythicTargeterSection> config) {
        this.config = config;
    }

    @EventHandler
    public void onTargeterLoad(MythicTargeterLoadEvent event) {
        if (!TeamMembersTargeter.TARGETER_ID.equalsIgnoreCase(event.getTargeterName())) {
            return;
        }
        event.register(new TeamMembersTargeter(config));
    }
}
