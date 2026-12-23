package emaki.jiuwu.craft.corelib.api.debug;
import emaki.jiuwu.craft.corelib.api.debug.ActionDebugRunner;

import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;

import emaki.jiuwu.craft.corelib.api.action.pipeline.ActionEngine;
import emaki.jiuwu.craft.corelib.api.action.pipeline.registry.StageRegistry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;

public final class DebugCommand {

    private static final Set<String> SHARED_MODULES = Set.of("action", "item_operation", "variables", "placeholder", "gui", "chat_input");

    private final DebugLoggerAccess debugLogger;
    private final Set<String> availableModules;
    private final String pluginName;

    public DebugCommand(DebugLoggerAccess debugLogger, Set<String> availableModules, String pluginName) {
        this.debugLogger = debugLogger;
        this.pluginName = Objects.requireNonNull(pluginName, "pluginName");
        LinkedHashSet<String> modules = new LinkedHashSet<>();
        if (availableModules != null) {
            availableModules.stream()
                    .filter(module -> module != null && !module.isBlank())
                    .map(String::toLowerCase)
                    .forEach(modules::add);
        }
        modules.addAll(SHARED_MODULES);
        this.availableModules = Collections.unmodifiableSet(modules);
    }

    public boolean handle(CommandSender sender, String[] args, MessageAccess messageService) {
        if (args.length == 0) {
            sendStatus(sender, messageService);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "status" -> sendStatus(sender, messageService);
            case "on" -> {
                debugLogger.enableAll();
                messageService.sendRaw(sender, message(messageService, "debug.command.all_enabled"));
            }
            case "off" -> {
                debugLogger.disableAll();
                messageService.sendRaw(sender, message(messageService, "debug.command.all_disabled"));
            }
            case "player" -> handlePlayer(sender, args, messageService);
            case "module" -> handleModule(sender, args, messageService);
            case "action" -> handleAction(sender, args, messageService);
            default -> sendStatus(sender, messageService);
        }
        return true;
    }

    public List<String> tabComplete(String[] args) {
        List<String> result = new ArrayList<>();
        if (args.length == 1) {
            for (String sub : List.of("status", "on", "off", "player", "module", "action")) {
                if (sub.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    result.add(sub);
                }
            }
            return result;
        }
        if (args.length == 2) {
            switch (args[0].toLowerCase(Locale.ROOT)) {
                case "player" -> {
                    String prefix = args[1].toLowerCase(Locale.ROOT);
                    Bukkit.getOnlinePlayers().stream()
                            .map(Player::getName)
                            .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(prefix))
                            .forEach(result::add);
                }
                case "module" -> {
                    String prefix = args[1].toLowerCase(Locale.ROOT);
                    availableModules.stream()
                            .filter(module -> module.startsWith(prefix))
                            .forEach(result::add);
                }
                case "action" -> {
                    String prefix = args[1].toLowerCase(Locale.ROOT);
                    for (String mode : ActionDebugRunner.MODES) {
                        if (mode.startsWith(prefix)) {
                            result.add(mode);
                        }
                    }
                }
                default -> {
                }
            }
        }
        if (args.length == 3 && "action".equalsIgnoreCase(args[0]) && "run".equalsIgnoreCase(args[1])) {
            String prefix = args[2].toLowerCase(Locale.ROOT);
            for (String mode : ActionDebugRunner.RUN_MODES) {
                if (mode.startsWith(prefix)) {
                    result.add(mode);
                }
            }
        }
        return result;
    }

    private void handlePlayer(CommandSender sender, String[] args, MessageAccess messageService) {
        if (args.length < 2) {
            messageService.sendRaw(sender, message(messageService, "debug.command.available_modules",
                    Map.of("modules", String.join(", ", availableModules))));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            messageService.sendRaw(sender, message(messageService, "debug.command.player_not_found",
                    Map.of("player", args[1])));
            return;
        }
        boolean nowTracked = debugLogger.togglePlayer(target.getUniqueId());
        if (nowTracked) {
            messageService.sendRaw(sender, message(messageService, "debug.command.player_added",
                    Map.of("player", target.getName())));
        } else {
            messageService.sendRaw(sender, message(messageService, "debug.command.player_removed",
                    Map.of("player", target.getName())));
        }
    }

    private void handleAction(CommandSender sender, String[] args, MessageAccess messageService) {
        Plugin owner = EmakiCoreLibApi.ownerPlugin();
        ActionDebugRunner.MessageWriter writer =
                ActionDebugRunner.MessageWriter.of(messageService, sender);
        String[] tail = args.length > 1
                ? Arrays.copyOfRange(args, 1, args.length)
                : new String[0];
        ActionDebugRunner.Invocation invocation = ActionDebugRunner.parse(tail);
        if (invocation == null) {
            writer.send("command.action_debug_usage");
            return;
        }
        ActionEngine engine = serviceOrNull(ActionEngine.class);
        if (invocation.mode() == ActionDebugRunner.Mode.CHECK) {
            ActionDebugRunner.check(engine, sender, invocation.rawLine(), writer);
            return;
        }
        if (invocation.mode() == ActionDebugRunner.Mode.REGISTRY) {
            ActionDebugRunner.registry(serviceOrNull(StageRegistry.class), writer);
            return;
        }
        if (owner == null) {
            writer.send("command.action_unavailable");
            return;
        }
        Consumer<Runnable> dispatch = task -> {
            if (sender instanceof Player player) {
                EmakiCoreLibApi.scheduling().runForEntity(owner, player, task, () -> { });
            } else {
                EmakiCoreLibApi.scheduling().runGlobal(owner, task);
            }
        };
        Player caster = sender instanceof Player resolved ? resolved : null;
        ActionDebugRunner.run(engine, owner, caster, sender, invocation.rawLine(),
                invocation.mode() == ActionDebugRunner.Mode.SHADOW, writer, dispatch);
    }

    private static <T> T serviceOrNull(Class<T> type) {
        try {
            return EmakiCoreLibApi.requireService(type);
        } catch (Exception exception) {
            return null;
        }
    }

    private void handleModule(CommandSender sender, String[] args, MessageAccess messageService) {
        if (args.length < 2) {
            messageService.sendRaw(sender, message(messageService, "debug.command.available_modules",
                    Map.of("modules", String.join(", ", availableModules))));
            return;
        }
        String module = args[1].toLowerCase(Locale.ROOT);
        boolean nowEnabled = debugLogger.toggleModule(module);
        if (nowEnabled) {
            messageService.sendRaw(sender, message(messageService, "debug.command.module_enabled",
                    Map.of("module", module)));
        } else {
            messageService.sendRaw(sender, message(messageService, "debug.command.module_disabled",
                    Map.of("module", module)));
        }
    }

    private void sendStatus(CommandSender sender, MessageAccess messageService) {
        messageService.sendRaw(sender,
            message(messageService, "debug.command.status_header", Map.of("plugin", pluginName)));
        if (debugLogger.isGlobalEnabled()) {
            messageService.sendRaw(sender, message(messageService, "debug.command.status_enabled"));
        } else {
            messageService.sendRaw(sender, message(messageService, "debug.command.status_disabled"));
        }
        Set<UUID> players = debugLogger.trackedPlayers();
        if (players.isEmpty()) {
            messageService.sendRaw(sender, message(messageService, "debug.command.tracked_players",
                    Map.of("players", "*")));
        } else {
            List<String> names = new ArrayList<>();
            for (UUID uuid : players) {
                Player player = Bukkit.getPlayer(uuid);
                names.add(player != null ? player.getName() : uuid.toString());
            }
            messageService.sendRaw(sender, message(messageService, "debug.command.tracked_players",
                    Map.of("players", String.join(", ", names))));
        }
        Set<String> modules = debugLogger.enabledModules();
        messageService.sendRaw(sender, message(messageService, "debug.command.tracked_modules",
                Map.of("modules", modules.isEmpty() ? "*" : String.join(", ", modules))));
        messageService.sendRaw(sender, message(messageService, "debug.command.available_modules",
                Map.of("modules", String.join(", ", availableModules))));
    }

    private String message(MessageAccess messageService, String key) {
        return message(messageService, key, Map.of());
    }

    private String message(MessageAccess messageService, String key, Map<String, ?> replacements) {
        String resolved = messageService.message(key, replacements);
        if (!key.equals(resolved)) {
            return resolved;
        }
        String template = debugLogger.resolveTemplate(key);
        return replacements == null || replacements.isEmpty()
                ? template
                : Texts.formatTemplate(template, replacements);
    }
}
