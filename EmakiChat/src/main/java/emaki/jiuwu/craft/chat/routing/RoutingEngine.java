package emaki.jiuwu.craft.chat.routing;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.chat.config.AppConfig.ChannelDefinition;
import emaki.jiuwu.craft.chat.state.PlayerChannelStateStore;
import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.corelib.service.MessageService;

public final class RoutingEngine {

    private static final String FALLBACK_FORMAT = "<white>%player%</white>: %message%";

    private final PlayerChannelStateStore stateStore;
    private final TeamLookup teamLookup;
    private final MessageService messages;
    private emaki.jiuwu.craft.chat.apiimpl.ChatApiService apiService;
    private boolean teamWarned;

    public RoutingEngine(PlayerChannelStateStore stateStore, TeamLookup teamLookup, MessageService messages) {
        this.stateStore = stateStore;
        this.teamLookup = teamLookup;
        this.messages = messages;
    }

    public void attachApiService(emaki.jiuwu.craft.chat.apiimpl.ChatApiService apiService) {
        this.apiService = apiService;
    }

    public void deliver(Player sender, ChannelDefinition channel, String message) {
        String scopeType = channel.scopeType() == null ? "" : channel.scopeType().trim().toLowerCase();
        if (channel.scopeType() != null && channel.scopeType().equalsIgnoreCase("team") && !teamLookup.available()) {
            warnTeamDegradeOnce(sender);
            scopeType = "world";
        }
        Set<Player> receivers = switch (scopeType) {
            case "global" -> globalReceivers(sender, channel);
            case "world" -> worldReceivers(sender, channel);
            case "radius" -> radiusReceivers(sender, channel);
            case "permission" -> permissionReceivers(sender, channel);
            case "team" -> teamReceivers(sender, channel);
            default -> worldReceivers(sender, channel);
        };
        if ("radius".equals(scopeType) && receivers.stream().allMatch(p -> p.equals(sender))) {
            messages.send(sender, LogTag.CHAT, "chat.nearby_empty", Map.of());
        }
        net.kyori.adventure.text.Component component = render(sender, channel, message);
        for (Player receiver : receivers) {
            messages.sendComponent(receiver, component);
        }
        if ("global".equals(scopeType)) {
            messages.sendComponent(Bukkit.getConsoleSender(), component);
        }
        if (apiService != null) {
            apiService.fireMessage(new emaki.jiuwu.craft.chat.api.message.ChatMessage(
                    String.valueOf(System.nanoTime()), channel.id(), sender.getUniqueId(),
                    sender.getName(), message, System.currentTimeMillis(), System.currentTimeMillis()));
        }
    }

    private Set<Player> globalReceivers(Player sender, ChannelDefinition channel) {
        Set<Player> result = new LinkedHashSet<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (visible(player, channel)) {
                result.add(player);
            }
        }
        return result;
    }

    private Set<Player> worldReceivers(Player sender, ChannelDefinition channel) {
        Set<Player> result = new LinkedHashSet<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getWorld().equals(sender.getWorld()) && visible(player, channel)) {
                result.add(player);
            }
        }
        return result;
    }

    private Set<Player> radiusReceivers(Player sender, ChannelDefinition channel) {
        double radius = parseRadius(channel.scopeValue());
        Location origin = sender.getLocation();
        Set<Player> result = new LinkedHashSet<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.getWorld().equals(sender.getWorld()) || !visible(player, channel)) {
                continue;
            }
            if (player.getLocation().distanceSquared(origin) <= radius * radius) {
                result.add(player);
            }
        }
        if (result.isEmpty()) {
            result.add(sender);
        }
        return result;
    }

    private Set<Player> permissionReceivers(Player sender, ChannelDefinition channel) {
        String permission = channel.scopeValue();
        if (permission == null || permission.isBlank()) {
            permission = channel.permission();
        }
        Set<Player> result = new LinkedHashSet<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if ((permission == null || permission.isBlank() || player.hasPermission(permission))
                    && visible(player, channel)) {
                result.add(player);
            }
        }
        return result;
    }

    private Set<Player> teamReceivers(Player sender, ChannelDefinition channel) {
        Set<UUID> teammates = teamLookup.teammates(sender.getUniqueId());
        Set<Player> result = new LinkedHashSet<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (teammates.contains(player.getUniqueId()) && visible(player, channel)) {
                result.add(player);
            }
        }
        return result;
    }

    private boolean visible(Player player, ChannelDefinition channel) {
        return channel.isForced() || !stateStore.get(player.getUniqueId()).hidden(channel.id());
    }

    private net.kyori.adventure.text.Component render(Player sender, ChannelDefinition channel, String message) {
        String template = channel.format() == null || channel.format().isBlank() ? FALLBACK_FORMAT : channel.format();
        String filled = template
                .replace("%player%", escape(sender.getName()))
                .replace("%message%", escape(message));
        return messages.render(filled);
    }

    private static String escape(String value) {
        return value == null ? "" : value.replace("<", "\\<");
    }

    private void warnTeamDegradeOnce(Player sender) {
        if (teamWarned) {
            return;
        }
        teamWarned = true;
        messages.warning(LogTag.CHAT, "chat.team_degraded", Map.of());
    }

    private static double parseRadius(String value) {
        try {
            return value == null ? 0 : Double.parseDouble(value.trim());
        } catch (NumberFormatException exception) {
            return 0;
        }
    }
}
