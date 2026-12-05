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

/**
 * 消息路由引擎：五类范围（全局/世界/半径/权限组/队伍）接收者计算 + 渲染投递。
 *
 * <p>线程模型：只做内存计算（读在线玩家状态），渲染一次（ViewerUnaware，格式对全体相同）
 * 后经 Adventure 投递。易错点半径内仅发送者→提示「附近无人」；世界未加载→丢弃并记录；队伍范围
 * 依赖缺失→降级世界并告警一次。</p>
 */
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

    /** 接入 API 事件派发 (可空; API 未启用时不影响路由)。 */
    public void attachApiService(emaki.jiuwu.craft.chat.apiimpl.ChatApiService apiService) {
        this.apiService = apiService;
    }

    /**
     * 投递一条频道消息：计算接收者、渲染一次、发送给接收者（全局含控制台），并处理易错点。
     */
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
        // 半径内除发送者无人时提示「附近无人」，不是静默丢弃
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
        // API 事件: 投递完成后派发消息事件 (ChatMessageEvent)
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
            result.add(sender); // 至少含发送者
        }
        return result;
    }

    private Set<Player> permissionReceivers(Player sender, ChannelDefinition channel) {
        // 权限组频道的接收权限取 scope_value (配置注释: permission 类型时为权限节点),
        // channel.permission() 是发送权限字段, 不能用作接收者过滤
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

    /** 接收可见性：未关闭该频道接收，或频道强制（不可隐藏）。 */
    private boolean visible(Player player, ChannelDefinition channel) {
        return channel.isForced() || !stateStore.get(player.getUniqueId()).hidden(channel.id());
    }

    /** 渲染一次（ViewerUnaware） 占位符替换并对用户输入转义，防 MiniMessage 注入。 */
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
