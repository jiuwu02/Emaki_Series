package emaki.jiuwu.craft.team.integration;

import java.util.Locale;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import io.lumine.mythic.bukkit.events.MythicConditionLoadEvent;

final class TeamConditionLoadListener implements Listener {

    @EventHandler
    public void onConditionLoad(MythicConditionLoadEvent event) {
        switch (event.getConditionName().toLowerCase(Locale.ROOT)) {
            case "same_team" -> event.register(new TeamMetaCondition(true));
            case "not_same_team" -> event.register(new TeamMetaCondition(false));
            default -> {
            }
        }
    }
}
