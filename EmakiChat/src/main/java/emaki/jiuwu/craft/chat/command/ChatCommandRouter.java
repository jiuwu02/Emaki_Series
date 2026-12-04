package emaki.jiuwu.craft.chat.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.chat.ChatService;
import emaki.jiuwu.craft.chat.channel.ChannelRegistry;
import emaki.jiuwu.craft.chat.config.AppConfig.ChannelDefinition;
import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.corelib.service.MessageService;

/**
 * /emakichat 子命令分发（5.1）：channel list|switch|send|toggle|create|delete|set、reload、状态摘要。
 */
public final class ChatCommandRouter {

    private final ChatService chatService;
    private final ChannelRegistry registry;
    private final MessageService messages;
    private final Runnable reload;
    private final String version;

    public ChatCommandRouter(ChatService chatService, ChannelRegistry registry, MessageService messages,
            Runnable reload, String version) {
        this.chatService = chatService;
        this.registry = registry;
        this.messages = messages;
        this.reload = reload;
        this.version = version;
    }

    public void route(CommandSender sender, String[] args) {
        if (args.length == 0) {
            messages.send(sender, LogTag.COMMAND, "command.status", Map.of("version", version,
                    "channels", String.valueOf(registry.snapshot().size())));
            return;
        }
        switch (args[0].toLowerCase()) {
            case "channel" -> routeChannel(sender, args);
            case "reload" -> {
                if (sender.hasPermission("emakichat.admin.reload")) {
                    reload.run();
                    messages.send(sender, LogTag.RELOAD, "command.reloaded", Map.of());
                } else {
                    deny(sender);
                }
            }
            default -> messages.send(sender, LogTag.COMMAND, "command.unknown", Map.of("command", args[0]));
        }
    }

    private void routeChannel(CommandSender sender, String[] args) {
        if (args.length < 2) {
            messages.send(sender, LogTag.COMMAND, "command.usage", Map.of("usage", "channel <list|switch|send|toggle|create|delete|set>"));
            return;
        }
        String action = args[1].toLowerCase();
        switch (action) {
            case "list" -> {
                if (!sender.hasPermission("emakichat.chat.list")) { deny(sender); return; }
                List<String> lines = new ArrayList<>();
                for (ChannelDefinition channel : chatService.listVisible(player(sender))) {
                    lines.add(channel.id());
                }
                messages.send(sender, LogTag.COMMAND, "command.channel_list", Map.of("channels", String.join(", ", lines)));
            }
            case "switch" -> {
                if (args.length < 3) { usage(sender, "channel switch <channel>"); return; }
                Player player = requirePlayer(sender);
                if (player == null) return;
                if (!player.hasPermission("emakichat.chat." + args[2]) && !player.hasPermission("emakichat.admin.channel")) { deny(player); return; }
                chatService.switchChannel(player, args[2]);
            }
            case "send" -> {
                if (args.length < 4) { usage(sender, "channel send <channel> <message>"); return; }
                Player player = requirePlayer(sender);
                if (player == null) return;
                if (!player.hasPermission("emakichat.chat." + args[2]) && !player.hasPermission("emakichat.admin.channel")) { deny(player); return; }
                chatService.sendOnce(player, args[2], join(args, 3));
            }
            case "toggle" -> {
                if (args.length < 3) { usage(sender, "channel toggle <channel>"); return; }
                Player player = requirePlayer(sender);
                if (player == null) return;
                if (!player.hasPermission("emakichat.chat.toggle")) { deny(player); return; }
                chatService.toggleReceive(player, args[2]);
            }
            case "create" -> {
                if (!sender.hasPermission("emakichat.admin.channel")) { deny(sender); return; }
                if (args.length < 3) { usage(sender, "channel create <id>"); return; }
                String id = args[2];
                ChannelDefinition definition = new ChannelDefinition(id, id, "global", "",
                        "<white>%player%</white>: %message%", 0, "", false, false, true);
                registry.create(definition).ifPresentOrElse(
                        error -> messages.send(sender, LogTag.COMMAND, "command.channel_error", Map.of("error", error)),
                        () -> messages.send(sender, LogTag.COMMAND, "command.channel_created", Map.of("channel", id)));
            }
            case "delete" -> {
                if (!sender.hasPermission("emakichat.admin.channel")) { deny(sender); return; }
                if (args.length < 3) { usage(sender, "channel delete <id>"); return; }
                registry.delete(args[2]).ifPresentOrElse(
                        error -> messages.send(sender, LogTag.COMMAND, "command.channel_error", Map.of("error", error)),
                        () -> messages.send(sender, LogTag.COMMAND, "command.channel_deleted", Map.of("channel", args[2])));
            }
            case "set" -> {
                if (!sender.hasPermission("emakichat.admin.channel")) { deny(sender); return; }
                if (args.length < 5) { usage(sender, "channel set <id> <field> <value>"); return; }
                registry.setField(args[2], args[3], args[4]).ifPresentOrElse(
                        error -> messages.send(sender, LogTag.COMMAND, "command.channel_error", Map.of("error", error)),
                        () -> messages.send(sender, LogTag.COMMAND, "command.channel_set", Map.of("channel", args[2], "field", args[3])));
            }
            default -> messages.send(sender, LogTag.COMMAND, "command.unknown", Map.of("command", action));
        }
    }

    public List<String> suggest(CommandSender sender, String[] args) {
        if (args.length <= 1) {
            return filter(List.of("channel", "reload"), args.length == 0 ? "" : args[0]);
        }
        if (args[0].equalsIgnoreCase("channel") && args.length == 2) {
            return filter(List.of("list", "switch", "send", "toggle", "create", "delete", "set"), args[1]);
        }
        return List.of();
    }

    private static List<String> filter(List<String> options, String prefix) {
        String lower = prefix.toLowerCase();
        List<String> result = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase().startsWith(lower)) {
                result.add(option);
            }
        }
        return result;
    }

    private static String join(String[] args, int from) {
        return String.join(" ", java.util.Arrays.copyOfRange(args, from, args.length));
    }

    private Player player(CommandSender sender) {
        return sender instanceof Player player ? player : null;
    }

    private Player requirePlayer(CommandSender sender) {
        Player player = player(sender);
        if (player == null) {
            messages.send(sender, LogTag.COMMAND, "command.player_only", Map.of());
        }
        return player;
    }

    private void usage(CommandSender sender, String usage) {
        messages.send(sender, LogTag.COMMAND, "command.usage", Map.of("usage", usage));
    }

    private void deny(CommandSender sender) {
        messages.send(sender, LogTag.COMMAND, "command.no_permission", Map.of());
    }
}
