package emaki.jiuwu.craft.dummy.command;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.dummy.scenario.ScenarioDefinition;
import emaki.jiuwu.craft.dummy.scenario.ScenarioEngine;
import emaki.jiuwu.craft.dummy.scenario.ScenarioRunner;
import emaki.jiuwu.craft.dummy.session.DummyManager;
import emaki.jiuwu.craft.dummy.session.DummySession;
import emaki.jiuwu.craft.dummy.transport.TransportEndpoint;
import emaki.jiuwu.craft.corelib.api.command.CommandKeys;
import emaki.jiuwu.craft.corelib.api.command.CommandTabHelper;
import emaki.jiuwu.craft.corelib.api.debug.DebugCommand;

public final class DummyCommandRouter {

    private static final List<String> SUB_COMMANDS = List.of(
            "help", "join", "leave", "say", "cmd", "walk", "look", "interact", "attack",
            "click", "teleport", "exp", "inv", "list", "scenario", "stop-all",
                "swing", "sneak", "drop", "hotbar", "use", "interact-entity", "hit", "dig",
            "swap", "release", "left-click-air", "state", "block", "debug");
    private static final List<String> SCENARIO_ACTIONS = List.of("run", "stop");
    private static final String PERMISSION_ADMIN = "emakidummy.admin";
    private static final String PERMISSION_DEBUG = "emakidummy.debug";

    private final MessageAccess messages;
    private final DummyManager manager;
    private final ScenarioEngine engine;
    private final DebugCommand debugCommand;

    public DummyCommandRouter(MessageAccess messages, DummyManager manager, ScenarioEngine engine,
            DebugCommand debugCommand) {
        this.messages = messages;
        this.manager = manager;
        this.engine = engine;
        this.debugCommand = debugCommand;
    }

    public void route(CommandSender sender, String[] args) {
        if (args.length == 0) {
            sendHelpPage(sender, helpRoot(), List.of());
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "help" -> sendHelpPage(sender, helpRoot(), Arrays.asList(args).subList(1, args.length));
            case "join" -> routeJoin(sender, args);
            case "leave" -> routeLeave(sender, args);
            case "say" -> routeSay(sender, args);
            case "cmd" -> routeCommand(sender, args);
            case "walk" -> routeWalk(sender, args);
            case "look" -> routeLook(sender, args);
            case "interact" -> routeInteract(sender, args);
            case "attack" -> routeAttack(sender, args);
            case "click" -> routeClick(sender, args);
            case "teleport" -> routeTeleport(sender, args);
            case "exp" -> routeExp(sender, args);
            case "inv" -> routeInv(sender, args);
            case "list" -> routeList(sender);
            case "scenario" -> routeScenario(sender, args);
            case "stop-all" -> routeStopAll(sender);
            case "swing" -> routeSwing(sender, args);
            case "sneak" -> routeSneak(sender, args);
            case "drop" -> routeDrop(sender, args);
            case "hotbar" -> routeHotbar(sender, args);
            case "use" -> routeUse(sender, args);
            case "interact-entity" -> routeInteractEntity(sender, args);
            case "hit" -> routeHit(sender, args);
            case "dig" -> routeDig(sender, args);
            case "swap" -> routeSwap(sender, args);
            case "release" -> routeRelease(sender, args);
            case "left-click-air" -> routeLeftClickAir(sender, args);
            case "state" -> routeState(sender, args);
            case "block" -> routeBlock(sender, args);
            case "debug" -> routeDebug(sender, args);
            default -> messages.send(sender, "general.unknown_command", Map.of("sub", args[0]));
        }
    }

    public Collection<String> suggest(CommandSender sender, String[] args) {
        if (args.length <= 1) {
            List<String> subcommands = new ArrayList<>(SUB_COMMANDS);
            if (!sender.hasPermission(PERMISSION_ADMIN)) {
                subcommands.remove("scenario");
                subcommands.remove("stop-all");
            }
            if (!sender.hasPermission(PERMISSION_DEBUG) && !sender.hasPermission(PERMISSION_ADMIN)) {
                subcommands.remove("debug");
            }
            return prefixFilter(subcommands, args.length == 0 ? "" : args[0]);
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if ("debug".equals(sub) && args.length > 1 && debugCommand != null) {
            return debugCommand.tabComplete(Arrays.copyOfRange(args, 1, args.length));
        }
        if ("click".equals(sub) && args.length == 3) {
            return CommandTabHelper.completeIntRange(args[2], 0, 53);
        }
        if ("inv".equals(sub) && args.length == 3) {
            return prefixFilter(materialNames(), args[2]);
        }
        if ("sneak".equals(sub) && args.length == 3) {
            return prefixFilter(List.of("on", "off", "toggle"), args[2]);
        }
        if ("hotbar".equals(sub) && args.length == 3) {
            return CommandTabHelper.completeIntRange(args[2], 1, 9);
        }
        if ("drop".equals(sub) && args.length == 3) {
            return prefixFilter(List.of("all", "--sneak"), args[2]);
        }
        if (("swing".equals(sub) || "use".equals(sub)) && args.length == 3) {
            return prefixFilter(List.of("main", "off"), args[2]);
        }
        if (("hit".equals(sub) || "interact-entity".equals(sub)) && args.length == 3) {
            return prefixFilter(List.of("--wait", "--sneak"), args[2]);
        }
        if (("dig".equals(sub) || "interact".equals(sub)) && args.length >= 3) {
            return prefixFilter(List.of("--sneak"), args[args.length - 1]);
        }
        if (List.of("leave", "say", "cmd", "walk", "look", "interact", "attack", "click",
                "teleport", "exp", "inv", "swing", "sneak", "drop", "hotbar", "use",
                "interact-entity", "hit", "dig", "swap", "release", "left-click-air",
                "state", "block").contains(sub)) {
            return dummyNames(args);
        }
        if ("scenario".equals(sub) && sender.hasPermission(PERMISSION_ADMIN)) {
            if (args.length == 2) {
                return prefixFilter(SCENARIO_ACTIONS, args[1]);
            }
            if (args.length == 3) {
                return prefixFilter(engine.ids().stream().sorted().toList(), args[2]);
            }
        }
        return List.of();
    }

    private void routeDebug(CommandSender sender, String[] args) {
        if (!sender.hasPermission(PERMISSION_DEBUG) && !sender.hasPermission(PERMISSION_ADMIN)) {
            messages.send(sender, CommandKeys.NO_PERMISSION);
            return;
        }
        if (debugCommand == null) {
            messages.send(sender, "general.unknown_command");
            return;
        }
        debugCommand.handle(sender, Arrays.copyOfRange(args, 1, args.length), messages);
    }

    private void routeJoin(CommandSender sender, String[] args) {
        String name = args.length >= 2 ? args[1] : manager.nextName();
        DummyManager.JoinResult result = manager.join(name);
        TransportEndpoint endpoint = manager.endpoint();
        switch (result.outcome()) {
            case OK -> messages.send(sender, "command.join.connecting", Map.of(
                    "name", name, "host", endpoint.host(), "port", endpoint.port()));
            case DUPLICATE -> messages.send(sender, "command.join.duplicate", Map.of("name", name));
            case LIMIT -> messages.send(sender, "command.join.limit", Map.of("limit", result.detail()));
            case INVALID_NAME -> messages.send(sender, "general.invalid_args");
            case FAILED -> messages.send(sender, "command.join.failed", Map.of(
                    "name", name, "reason", result.detail()));
        }
    }

    private void routeLeave(CommandSender sender, String[] args) {
        if (args.length < 2) {
            messages.send(sender, "command.leave.usage");
            return;
        }
        DummyManager.LeaveOutcome outcome = manager.leave(args[1]);
        if (outcome == DummyManager.LeaveOutcome.NOT_FOUND) {
            messages.send(sender, "command.leave.not_found", Map.of("name", args[1]));
            return;
        }
        messages.send(sender, "command.leave.done", Map.of("name", args[1]));
    }

    private void routeSay(CommandSender sender, String[] args) {
        if (args.length < 3) {
            messages.send(sender, "command.say.usage");
            return;
        }
        String text = joinArgs(args, 2);
        if (!manager.say(args[1], text)) {
            messages.send(sender, "command.say.not_found", Map.of("name", args[1]));
            return;
        }
        messages.send(sender, "command.say.sent", Map.of("name", args[1], "text", text));
    }

    private void routeCommand(CommandSender sender, String[] args) {
        if (args.length < 3) {
            messages.send(sender, "command.cmd.usage");
            return;
        }
        int index = 2;
        int delayTicks = 0;
        boolean hasDelay = false;
        if ("--delay".equalsIgnoreCase(args[index])) {
            if (args.length < 5) {
                messages.send(sender, "command.cmd.usage");
                return;
            }
            try {
                delayTicks = Integer.parseInt(args[index + 1]);
            } catch (NumberFormatException failure) {
                messages.send(sender, "general.invalid_args");
                return;
            }
            if (delayTicks < 0) {
                messages.send(sender, "general.invalid_args");
                return;
            }
            hasDelay = true;
            index += 2;
        }
        if (index >= args.length) {
            messages.send(sender, "command.cmd.usage");
            return;
        }
        String raw = joinArgs(args, index);
        List<String> commands = new ArrayList<>();
        for (String part : raw.split("\\|\\|")) {
            if (!part.isBlank()) {
                commands.add(part.trim());
            }
        }
        if (commands.isEmpty()) {
            messages.send(sender, "command.cmd.usage");
            return;
        }
        if (commands.size() == 1 && !hasDelay) {
            String command = commands.get(0);
            if (!manager.runCommand(args[1], command)) {
                messages.send(sender, "command.cmd.not_found", Map.of("name", args[1]));
                return;
            }
            messages.send(sender, "command.cmd.sent", Map.of("name", args[1], "command", command));
            return;
        }
        int step = Math.max(1, delayTicks);
        int count = manager.queueCommands(args[1], step, commands);
        if (count == -1) {
            messages.send(sender, "command.cmd.not_found", Map.of("name", args[1]));
            return;
        }
        if (count < 0) {
            messages.send(sender, "general.invalid_args");
            return;
        }
        messages.send(sender, "command.cmd.queued", Map.of(
                "name", args[1],
                "count", String.valueOf(count),
                "delay", String.valueOf(step)));
    }

    private void routeWalk(CommandSender sender, String[] args) {
        if (args.length < 5) {
            messages.send(sender, "command.walk.usage");
            return;
        }
        double x;
        double y;
        double z;
        try {
            x = Double.parseDouble(args[2]);
            y = Double.parseDouble(args[3]);
            z = Double.parseDouble(args[4]);
        } catch (NumberFormatException failure) {
            messages.send(sender, "general.invalid_args");
            return;
        }
        if (!manager.startWalk(args[1], x, y, z)) {
            messages.send(sender, "command.walk.not_found", Map.of("name", args[1]));
            return;
        }
        messages.send(sender, "command.walk.started", Map.of(
                "name", args[1], "x", args[2], "y", args[3], "z", args[4]));
    }

    private void routeLook(CommandSender sender, String[] args) {
        if (args.length < 4) {
            messages.send(sender, "command.look.usage");
            return;
        }
        float yaw;
        float pitch;
        try {
            yaw = Float.parseFloat(args[2]);
            pitch = Float.parseFloat(args[3]);
        } catch (NumberFormatException failure) {
            messages.send(sender, "general.invalid_args");
            return;
        }
        if (!manager.look(args[1], yaw, pitch)) {
            messages.send(sender, "command.look.not_found", Map.of("name", args[1]));
            return;
        }
        messages.send(sender, "command.look.done", Map.of(
                "name", args[1], "yaw", args[2], "pitch", args[3]));
    }

    private void routeInteract(CommandSender sender, String[] args) {
        if (args.length < 2) {
            messages.send(sender, "command.interact.usage");
            return;
        }
        boolean sneak = false;
        List<String> positional = new ArrayList<>();
        for (int index = 2; index < args.length; index++) {
            if ("--sneak".equalsIgnoreCase(args[index])) {
                sneak = true;
            } else {
                positional.add(args[index]);
            }
        }
        if (!positional.isEmpty() && positional.size() != 3) {
            messages.send(sender, "command.interact.usage");
            return;
        }
        Double x = null;
        Double y = null;
        Double z = null;
        if (positional.size() == 3) {
            try {
                x = Double.parseDouble(positional.get(0));
                y = Double.parseDouble(positional.get(1));
                z = Double.parseDouble(positional.get(2));
            } catch (NumberFormatException failure) {
                messages.send(sender, "general.invalid_args");
                return;
            }
        }
        DummyManager.InteractOutcome outcome = manager.interact(args[1], x, y, z, sneak);
        if (outcome.code() == -1) {
            messages.send(sender, "command.interact.not_found", Map.of("name", args[1]));
            return;
        }
        if (outcome.code() != 0) {
            messages.send(sender, "general.invalid_args");
            return;
        }
        messages.send(sender, "command.interact.done", Map.of(
                "name", args[1], "block", outcome.block()));
    }

    private void routeAttack(CommandSender sender, String[] args) {
        if (args.length < 2) {
            messages.send(sender, "command.attack.usage");
            return;
        }
        int entityId = manager.attack(args[1]);
        if (entityId == -2) {
            messages.send(sender, "command.attack.not_found", Map.of("name", args[1]));
            return;
        }
        if (entityId == -1) {
            messages.send(sender, "command.attack.no_target", Map.of("name", args[1]));
            return;
        }
        messages.send(sender, "command.attack.done", Map.of(
                "name", args[1], "entity", entityId));
    }

    private void routeSwing(CommandSender sender, String[] args) {
        if (args.length < 2 || args.length > 3) {
            messages.send(sender, "command.swing.usage");
            return;
        }
        boolean offHand = args.length == 3 && "off".equalsIgnoreCase(args[2]);
        int outcome = manager.swing(args[1], offHand);
        if (outcome == -1) {
            messages.send(sender, "command.swing.not_found", Map.of("name", args[1]));
            return;
        }
        if (outcome != 0) {
            messages.send(sender, "command.swing.no_pose", Map.of("name", args[1]));
            return;
        }
        messages.send(sender, "command.swing.done", Map.of(
                "name", args[1], "hand", offHand ? "off" : "main"));
    }

    private void routeSneak(CommandSender sender, String[] args) {
        if (args.length < 3) {
            messages.send(sender, "command.sneak.usage");
            return;
        }
        String mode = args[2].toLowerCase(Locale.ROOT);
        if (!List.of("on", "off", "toggle").contains(mode)) {
            messages.send(sender, "general.invalid_args");
            return;
        }
        int outcome = manager.sneak(args[1], mode);
        if (outcome == -1) {
            messages.send(sender, "command.sneak.not_found", Map.of("name", args[1]));
            return;
        }
        if (outcome < 0) {
            messages.send(sender, "command.sneak.no_pose", Map.of("name", args[1]));
            return;
        }
        messages.send(sender, "command.sneak.done", Map.of(
                "name", args[1], "state", outcome == 1 ? "on" : "off"));
    }

    private void routeDrop(CommandSender sender, String[] args) {
        if (args.length < 2 || args.length > 4) {
            messages.send(sender, "command.drop.usage");
            return;
        }
        boolean wholeStack = false;
        boolean sneak = false;
        for (int index = 2; index < args.length; index++) {
            if ("--sneak".equalsIgnoreCase(args[index])) {
                sneak = true;
            } else if ("all".equalsIgnoreCase(args[index])) {
                wholeStack = true;
            } else {
                messages.send(sender, "command.drop.usage");
                return;
            }
        }
        int outcome = manager.drop(args[1], wholeStack, sneak);
        if (outcome == -1) {
            messages.send(sender, "command.drop.not_found", Map.of("name", args[1]));
            return;
        }
        if (outcome != 0) {
            messages.send(sender, "command.drop.no_pose", Map.of("name", args[1]));
            return;
        }
        messages.send(sender, "command.drop.done", Map.of(
                "name", args[1], "mode", wholeStack ? "all" : "one"));
    }

    private void routeHotbar(CommandSender sender, String[] args) {
        if (args.length < 3) {
            messages.send(sender, "command.hotbar.usage");
            return;
        }
        int slot;
        try {
            slot = Integer.parseInt(args[2]);
        } catch (NumberFormatException failure) {
            messages.send(sender, "general.invalid_args");
            return;
        }
        if (slot < 1 || slot > 9) {
            messages.send(sender, "command.hotbar.out_of_range", Map.of("slot", args[2]));
            return;
        }
        int outcome = manager.hotbar(args[1], slot);
        if (outcome == -1) {
            messages.send(sender, "command.hotbar.not_found", Map.of("name", args[1]));
            return;
        }
        if (outcome == -3) {
            messages.send(sender, "command.hotbar.out_of_range", Map.of("slot", args[2]));
            return;
        }
        if (outcome != 0) {
            messages.send(sender, "command.hotbar.no_pose", Map.of("name", args[1]));
            return;
        }
        messages.send(sender, "command.hotbar.done", Map.of(
                "name", args[1], "slot", String.valueOf(slot)));
    }

    private void routeUse(CommandSender sender, String[] args) {
        if (args.length < 2 || args.length > 4) {
            messages.send(sender, "command.use.usage");
            return;
        }
        boolean offHand = false;
        int holdTicks = 0;
        int index = 2;
        if (index < args.length && ("main".equalsIgnoreCase(args[index])
                || "off".equalsIgnoreCase(args[index]))) {
            offHand = "off".equalsIgnoreCase(args[index]);
            index++;
        }
        if (index < args.length) {
            try {
                holdTicks = Integer.parseInt(args[index]);
            } catch (NumberFormatException failure) {
                messages.send(sender, "general.invalid_args");
                return;
            }
            if (holdTicks < 0) {
                messages.send(sender, "general.invalid_args");
                return;
            }
            index++;
        }
        if (index != args.length) {
            messages.send(sender, "command.use.usage");
            return;
        }
        int outcome = manager.useItem(args[1], offHand, holdTicks);
        if (outcome == -1) {
            messages.send(sender, "command.use.not_found", Map.of("name", args[1]));
            return;
        }
        if (outcome == -4) {
            messages.send(sender, "command.use.empty_hand", Map.of("name", args[1]));
            return;
        }
        if (outcome != 0) {
            messages.send(sender, "command.use.no_pose", Map.of("name", args[1]));
            return;
        }
        String hand = offHand ? "off" : "main";
        if (holdTicks > 0) {
            messages.send(sender, "command.use.hold_done", Map.of(
                    "name", args[1], "hand", hand, "ticks", String.valueOf(holdTicks)));
            return;
        }
        messages.send(sender, "command.use.done", Map.of("name", args[1], "hand", hand));
    }

    private void routeInteractEntity(CommandSender sender, String[] args) {
        if (args.length < 2) {
            messages.send(sender, "command.interact_entity.usage");
            return;
        }
        boolean sneak = false;
        int waitTicks = 0;
        for (int index = 2; index < args.length; index++) {
            String token = args[index].toLowerCase(Locale.ROOT);
            if ("--sneak".equals(token)) {
                sneak = true;
            } else if ("--wait".equals(token)) {
                if (index + 1 >= args.length) {
                    messages.send(sender, "command.interact_entity.usage");
                    return;
                }
                try {
                    waitTicks = Integer.parseInt(args[++index]);
                } catch (NumberFormatException failure) {
                    messages.send(sender, "general.invalid_args");
                    return;
                }
                if (waitTicks < 0) {
                    messages.send(sender, "general.invalid_args");
                    return;
                }
            } else {
                messages.send(sender, "command.interact_entity.usage");
                return;
            }
        }
        int entityId = manager.interactEntity(args[1], waitTicks, sneak);
        if (entityId == -2) {
            messages.send(sender, "command.interact_entity.not_found", Map.of("name", args[1]));
            return;
        }
        if (entityId == -1) {
            messages.send(sender, "command.interact_entity.no_target", Map.of("name", args[1]));
            return;
        }
        if (entityId == -3) {
            messages.send(sender, "command.interact_entity.queued", Map.of(
                    "name", args[1], "ticks", String.valueOf(waitTicks)));
            return;
        }
        messages.send(sender, "command.interact_entity.done", Map.of(
                "name", args[1], "entity", String.valueOf(entityId)));
    }

    private void routeHit(CommandSender sender, String[] args) {
        if (args.length < 2) {
            messages.send(sender, "command.hit.usage");
            return;
        }
        boolean sneak = false;
        int waitTicks = 0;
        for (int index = 2; index < args.length; index++) {
            String token = args[index].toLowerCase(Locale.ROOT);
            if ("--sneak".equals(token)) {
                sneak = true;
            } else if ("--wait".equals(token)) {
                if (index + 1 >= args.length) {
                    messages.send(sender, "command.hit.usage");
                    return;
                }
                try {
                    waitTicks = Integer.parseInt(args[++index]);
                } catch (NumberFormatException failure) {
                    messages.send(sender, "general.invalid_args");
                    return;
                }
                if (waitTicks < 0) {
                    messages.send(sender, "general.invalid_args");
                    return;
                }
            } else {
                messages.send(sender, "command.hit.usage");
                return;
            }
        }
        int entityId = manager.hit(args[1], waitTicks, sneak);
        if (entityId == -2) {
            messages.send(sender, "command.hit.not_found", Map.of("name", args[1]));
            return;
        }
        if (entityId == -1) {
            messages.send(sender, "command.hit.no_target", Map.of("name", args[1]));
            return;
        }
        if (entityId == -3) {
            messages.send(sender, "command.hit.queued", Map.of(
                    "name", args[1], "ticks", String.valueOf(waitTicks)));
            return;
        }
        messages.send(sender, "command.hit.done", Map.of(
                "name", args[1], "entity", String.valueOf(entityId)));
    }

    private void routeDig(CommandSender sender, String[] args) {
        if (args.length < 2) {
            messages.send(sender, "command.dig.usage");
            return;
        }
        boolean sneak = false;
        List<String> positional = new ArrayList<>();
        for (int index = 2; index < args.length; index++) {
            if ("--sneak".equalsIgnoreCase(args[index])) {
                sneak = true;
            } else {
                positional.add(args[index]);
            }
        }
        if (!positional.isEmpty() && positional.size() != 3) {
            messages.send(sender, "command.dig.usage");
            return;
        }
        Double x = null;
        Double y = null;
        Double z = null;
        if (positional.size() == 3) {
            try {
                x = Double.parseDouble(positional.get(0));
                y = Double.parseDouble(positional.get(1));
                z = Double.parseDouble(positional.get(2));
            } catch (NumberFormatException failure) {
                messages.send(sender, "general.invalid_args");
                return;
            }
        }
        DummyManager.InteractOutcome outcome = manager.dig(args[1], x, y, z, sneak);
        if (outcome.code() == -1) {
            messages.send(sender, "command.dig.not_found", Map.of("name", args[1]));
            return;
        }
        if (outcome.code() != 0) {
            messages.send(sender, "command.dig.no_pose", Map.of("name", args[1]));
            return;
        }
        messages.send(sender, "command.dig.done", Map.of(
                "name", args[1], "block", outcome.block()));
    }

    private void routeSwap(CommandSender sender, String[] args) {
        if (args.length != 2) {
            messages.send(sender, "command.swap.usage");
            return;
        }
        int outcome = manager.swap(args[1]);
        if (outcome == -1) {
            messages.send(sender, "command.swap.not_found", Map.of("name", args[1]));
            return;
        }
        if (outcome != 0) {
            messages.send(sender, "command.swap.no_pose", Map.of("name", args[1]));
            return;
        }
        messages.send(sender, "command.swap.done", Map.of("name", args[1]));
    }

    private void routeRelease(CommandSender sender, String[] args) {
        if (args.length != 2) {
            messages.send(sender, "command.release.usage");
            return;
        }
        int outcome = manager.release(args[1]);
        if (outcome == -1) {
            messages.send(sender, "command.release.not_found", Map.of("name", args[1]));
            return;
        }
        if (outcome != 0) {
            messages.send(sender, "command.release.no_pose", Map.of("name", args[1]));
            return;
        }
        messages.send(sender, "command.release.done", Map.of("name", args[1]));
    }

    private void routeLeftClickAir(CommandSender sender, String[] args) {
        if (args.length != 2) {
            messages.send(sender, "command.left_click_air.usage");
            return;
        }
        int outcome = manager.leftClickAir(args[1]);
        if (outcome == -1) {
            messages.send(sender, "command.left_click_air.not_found", Map.of("name", args[1]));
            return;
        }
        if (outcome != 0) {
            messages.send(sender, "command.left_click_air.no_pose", Map.of("name", args[1]));
            return;
        }
        messages.send(sender, "command.left_click_air.done", Map.of("name", args[1]));
    }

    private void routeState(CommandSender sender, String[] args) {
        if (args.length != 2) {
            messages.send(sender, "command.state.usage");
            return;
        }
        Player player = resolveDummyPlayer(args[1]);
        if (player == null) {
            messages.send(sender, "command.state.not_found", Map.of("name", args[1]));
            return;
        }
        List<AttributeInstance> attributes = new ArrayList<>();
        for (Attribute attribute : Registry.ATTRIBUTE) {
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance != null) {
                attributes.add(instance);
            }
        }
        attributes.sort(Comparator.comparing(instance -> instance.getAttribute().getKey().toString()));
        StringBuilder attributeText = new StringBuilder();
        for (AttributeInstance instance : attributes) {
            if (attributeText.length() > 0) {
                attributeText.append(", ");
            }
            attributeText.append(instance.getAttribute().getKey())
                    .append('=').append(formatNumber(instance.getValue()));
        }
        List<String> effects = new ArrayList<>();
        for (PotionEffect effect : player.getActivePotionEffects()) {
            effects.add(effect.getType().getKey() + "x" + effect.getAmplifier()
                    + "(" + effect.getDuration() + "t)");
        }
        effects.sort(String::compareTo);
        AttributeInstance maxAbsorption = player.getAttribute(Attribute.MAX_ABSORPTION);
        AttributeInstance maxHealth = player.getAttribute(Attribute.MAX_HEALTH);
        Location location = player.getLocation();
        messages.send(sender, "command.state.done", Map.ofEntries(
                Map.entry("name", args[1]),
                Map.entry("world", player.getWorld().getName()),
                Map.entry("x", formatNumber(location.getX())),
                Map.entry("y", formatNumber(location.getY())),
                Map.entry("z", formatNumber(location.getZ())),
                Map.entry("game_mode", player.getGameMode().name()),
                Map.entry("absorption", formatNumber(player.getAbsorptionAmount())),
                Map.entry("max_absorption", formatNumber(maxAbsorption == null ? 0D : maxAbsorption.getValue())),
                Map.entry("health", formatNumber(player.getHealth())),
                Map.entry("max_health", formatNumber(maxHealth == null ? 0D : maxHealth.getValue())),
                Map.entry("attributes", attributeText.length() == 0 ? "-" : attributeText.toString()),
                Map.entry("effects", effects.isEmpty() ? "-" : String.join(", ", effects))));
    }

    private void routeBlock(CommandSender sender, String[] args) {
        if (args.length != 4 && args.length != 5) {
            messages.send(sender, "command.block.usage");
            return;
        }
        World world = null;
        int coordinateStart;
        if (args.length == 5) {
            Player player = resolveDummyPlayer(args[1]);
            if (player != null) {
                world = player.getWorld();
            } else {
                world = Bukkit.getWorld(args[1]);
                if (world == null) {
                    messages.send(sender, "command.block.not_found", Map.of("name", args[1]));
                    return;
                }
            }
            coordinateStart = 2;
        } else {
            if (!(sender instanceof Player player)) {
                messages.send(sender, "command.block.usage");
                return;
            }
            world = player.getWorld();
            coordinateStart = 1;
        }
        double x;
        double y;
        double z;
        try {
            x = Double.parseDouble(args[coordinateStart]);
            y = Double.parseDouble(args[coordinateStart + 1]);
            z = Double.parseDouble(args[coordinateStart + 2]);
        } catch (NumberFormatException failure) {
            messages.send(sender, "general.invalid_args");
            return;
        }
        Block block = world.getBlockAt((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
        messages.send(sender, "command.block.done", Map.of(
                "world", world.getName(),
                "x", String.valueOf(block.getX()),
                "y", String.valueOf(block.getY()),
                "z", String.valueOf(block.getZ()),
                "type", block.getType().name(),
                "data", block.getBlockData().getAsString()));
    }
    private void routeClick(CommandSender sender, String[] args) {
        if (args.length < 3) {
            messages.send(sender, "command.click.usage");
            return;
        }
        int slot;
        try {
            slot = Integer.parseInt(args[2]);
        } catch (NumberFormatException failure) {
            messages.send(sender, "general.invalid_args");
            return;
        }
        int outcome = manager.click(args[1], slot);
        if (outcome == -1) {
            messages.send(sender, "command.click.not_found", Map.of("name", args[1]));
            return;
        }
        if (outcome != 0) {
            messages.send(sender, "command.click.no_window", Map.of("name", args[1]));
            return;
        }
        messages.send(sender, "command.click.done", Map.of(
                "name", args[1], "slot", slot));
    }

    private void routeTeleport(CommandSender sender, String[] args) {
        if (args.length != 2 && args.length != 5) {
            messages.send(sender, "command.teleport.usage");
            return;
        }
        double x = 0;
        double y = 0;
        double z = 0;
        if (args.length == 5) {
            try {
                x = Double.parseDouble(args[2]);
                y = Double.parseDouble(args[3]);
                z = Double.parseDouble(args[4]);
            } catch (NumberFormatException failure) {
                messages.send(sender, "general.invalid_args");
                return;
            }
        }
        Player player = resolveDummyPlayer(args[1]);
        if (player == null) {
            messages.send(sender, "command.teleport.not_found", Map.of("name", args[1]));
            return;
        }
        if (args.length == 5) {
            Location current = player.getLocation();
            player.teleport(new Location(current.getWorld(), x, y, z, current.getYaw(), current.getPitch()));
        }
        Location location = player.getLocation();
        messages.send(sender, args.length == 5 ? "command.teleport.done" : "command.teleport.position", Map.of(
                "name", args[1],
                "x", formatNumber(location.getX()),
                "y", formatNumber(location.getY()),
                "z", formatNumber(location.getZ())));
    }

    private void routeExp(CommandSender sender, String[] args) {
        if (args.length != 2) {
            messages.send(sender, "command.exp.usage");
            return;
        }
        Player player = resolveDummyPlayer(args[1]);
        if (player == null) {
            messages.send(sender, "command.exp.not_found", Map.of("name", args[1]));
            return;
        }
        messages.send(sender, "command.exp.done", Map.of(
                "name", args[1],
                "level", player.getLevel(),
                "exp", formatNumber(player.getExp() * 100.0D) + "%",
                "total", player.getTotalExperience()));
    }

    private void routeInv(CommandSender sender, String[] args) {
        if (args.length < 2 || args.length > 3) {
            messages.send(sender, "command.inv.usage");
            return;
        }
        Player player = resolveDummyPlayer(args[1]);
        if (player == null) {
            messages.send(sender, "command.inv.not_found", Map.of("name", args[1]));
            return;
        }
        Material material = null;
        if (args.length == 3) {
            material = Material.matchMaterial(args[2]);
            if (material == null) {
                messages.send(sender, "general.invalid_args");
                return;
            }
        }
        int slots = 0;
        int count = 0;
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (stack == null) {
                continue;
            }
            if (material != null && stack.getType() != material) {
                continue;
            }
            slots++;
            count += stack.getAmount();
        }
        if (material != null) {
            messages.send(sender, "command.inv.item", Map.of(
                    "name", args[1], "item", material.name(), "count", count));
            return;
        }
        messages.send(sender, "command.inv.done", Map.of(
                "name", args[1], "slots", slots, "count", count));
    }

    private void routeList(CommandSender sender) {
        List<DummySession> sessions = new ArrayList<>(manager.all());
        if (sessions.isEmpty()) {
            messages.send(sender, "command.list.empty");
            return;
        }
        messages.send(sender, "command.list.header", Map.of("count", sessions.size()));
        for (DummySession session : sessions) {
            messages.send(sender, "command.list.entry", Map.of(
                    "name", session.name(),
                    "state", session.state().name().toLowerCase(Locale.ROOT),
                    "position", describePosition(session)));
        }
    }

    private void routeScenario(CommandSender sender, String[] args) {
        if (!sender.hasPermission(PERMISSION_ADMIN)) {
            messages.send(sender, CommandKeys.NO_PERMISSION);
            return;
        }
        if (args.length < 3) {
            messages.send(sender, "command.scenario.usage");
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        String id = args[2];
        if ("run".equals(action)) {
            ScenarioEngine.RunOutcome outcome = engine.run(id, sender);
            switch (outcome) {
                case NOT_FOUND -> messages.send(sender, "command.scenario.not_found", Map.of("id", id));
                case BUSY -> {
                    ScenarioRunner active = engine.active();
                    messages.send(sender, "command.scenario.busy", Map.of(
                            "active", active == null ? "-" : active.id()));
                }
                case STARTED -> {
                    ScenarioDefinition definition = engine.definition(id);
                    List<String> players = definition == null ? List.of() : definition.players();
                    messages.send(sender, "command.scenario.started", Map.of(
                            "id", id, "players", String.join(",", players)));
                }
            }
            return;
        }
        if ("stop".equals(action)) {
            if (engine.stop(id)) {
                messages.send(sender, "command.scenario.stopped", Map.of("id", id));
                return;
            }
            messages.send(sender, "command.scenario.none_active");
            return;
        }
        messages.send(sender, "command.scenario.usage");
    }

    private void routeStopAll(CommandSender sender) {
        if (!sender.hasPermission(PERMISSION_ADMIN)) {
            messages.send(sender, CommandKeys.NO_PERMISSION);
            return;
        }
        engine.stopActive();
        int count = manager.stopAll();
        if (count == 0) {
            messages.send(sender, "command.stopall.none");
            return;
        }
        messages.send(sender, "command.stopall.done", Map.of("count", count));
    }


    private String helpRoot() {
        return "/edummy";
    }

    private void sendHelpPage(CommandSender sender, String root, List<String> path) {
        if (path.isEmpty()) {
            sendHelpLines(sender, root, "command.help_header",
                    "command.help_entry_join", "command.help_entry_leave", "command.help_entry_say",
                    "command.help_entry_cmd", "command.help_entry_walk", "command.help_entry_look",
                    "command.help_entry_interact", "command.help_entry_attack", "command.help_entry_click",
                    "command.help_entry_teleport", "command.help_entry_exp", "command.help_entry_inv",
                    "command.help_entry_list", "command.help_entry_swing", "command.help_entry_sneak",
                    "command.help_entry_drop", "command.help_entry_hotbar", "command.help_entry_use",
                    "command.help_entry_interact_entity", "command.help_entry_hit",
                    "command.help_entry_dig", "command.help_entry_swap",
                    "command.help_entry_release", "command.help_entry_left_click_air",
                    "command.help_entry_state", "command.help_entry_block");
            if (sender.hasPermission(PERMISSION_ADMIN)) {
                sendHelpLines(sender, root, "command.help_entry_scenario", "command.help_entry_stop_all");
            }
            sendHelpLines(sender, root, "command.help_entry_help");
            sendHelpFooter(sender);
            return;
        }
        switch (path.get(0).toLowerCase(Locale.ROOT)) {
            case "leave" -> sendNameHelp(sender, root, "command.help_leave_name_header",
                    "command.help_value_desc_leave_name", "leave");
            case "attack" -> sendNameHelp(sender, root, "command.help_attack_name_header",
                    "command.help_value_desc_attack_name", "attack");
            case "interact" -> sendNameHelp(sender, root, "command.help_interact_name_header",
                    "command.help_value_desc_interact_name", "interact");
            case "swing" -> sendNameHelp(sender, root, "command.help_swing_name_header",
                    "command.help_value_desc_swing_name", "swing");
            case "sneak" -> sendNameHelp(sender, root, "command.help_sneak_name_header",
                    "command.help_value_desc_sneak_name", "sneak");
            case "drop" -> sendNameHelp(sender, root, "command.help_drop_name_header",
                    "command.help_value_desc_drop_name", "drop");
            case "hotbar" -> sendNameHelp(sender, root, "command.help_hotbar_name_header",
                    "command.help_value_desc_hotbar_name", "hotbar");
            case "use" -> sendNameHelp(sender, root, "command.help_use_name_header",
                    "command.help_value_desc_use_name", "use");
            case "interact-entity" -> sendNameHelp(sender, root,
                    "command.help_interact_entity_name_header",
                    "command.help_value_desc_interact_entity_name", "interact-entity");
            case "hit" -> sendNameHelp(sender, root, "command.help_hit_name_header",
                    "command.help_value_desc_hit_name", "hit");
            case "dig" -> sendNameHelp(sender, root, "command.help_dig_name_header",
                    "command.help_value_desc_dig_name", "dig");
            case "swap" -> sendNameHelp(sender, root, "command.help_swap_name_header",
                    "command.help_value_desc_swap_name", "swap");
            case "release" -> sendNameHelp(sender, root, "command.help_release_name_header",
                    "command.help_value_desc_release_name", "release");
            case "left-click-air" -> sendNameHelp(sender, root,
                    "command.help_left_click_air_name_header",
                    "command.help_value_desc_left_click_air_name", "left-click-air");
            case "state" -> sendNameHelp(sender, root, "command.help_state_name_header",
                    "command.help_value_desc_state_name", "state");
            case "scenario" -> {
                if (sender.hasPermission(PERMISSION_ADMIN)) {
                    sendScenarioHelp(sender, root, path);
                } else {
                    sendHelpPage(sender, root, List.of());
                }
            }
            default -> sendHelpPage(sender, root, List.of());
        }
    }

    private void sendScenarioHelp(CommandSender sender, String root, List<String> path) {
        if (path.size() >= 2) {
            String action = path.get(1).toLowerCase(Locale.ROOT);
            if ("run".equals(action)) {
                sendValueHelp(sender, root, "command.help_scenario_run_id_header",
                        "command.help_value_desc_scenario_run_id", "scenario run", scenarioIds());
                return;
            }
            if ("stop".equals(action)) {
                sendValueHelp(sender, root, "command.help_scenario_stop_id_header",
                        "command.help_value_desc_scenario_stop_id", "scenario stop", scenarioIds());
                return;
            }
        }
        sendHelpLines(sender, root, "command.help_scenario_header",
                "command.help_scenario_entry_run", "command.help_scenario_entry_stop");
        sendHelpFooter(sender);
    }

    private void sendNameHelp(CommandSender sender, String root, String headerKey, String descKey, String command) {
        sendValueHelp(sender, root, headerKey, descKey, command, onlineDummyNames());
    }

    private void sendValueHelp(CommandSender sender, String root, String headerKey, String descKey,
            String command, List<String> values) {
        sendHelpLine(sender, messages.message(headerKey, Map.of("root", root)));
        if (values.isEmpty()) {
            sendHelpLine(sender, messages.message("command.help_value_empty"));
            sendHelpFooter(sender);
            return;
        }
        for (String value : values) {
            sendValueEntry(sender, value,
                    messages.message(descKey, Map.of("value", value)),
                    root + " " + command + " " + value);
        }
        sendHelpFooter(sender);
    }

    private List<String> onlineDummyNames() {
        List<String> names = new ArrayList<>();
        for (DummySession session : manager.all()) {
            names.add(session.name());
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    private List<String> scenarioIds() {
        return engine.ids().stream().sorted().toList();
    }

    private void sendValueEntry(CommandSender sender, String value, String desc, String run) {
        sendHelpLine(sender, messages.message("command.help_value_entry", Map.of(
                "value", value,
                "desc", desc,
                "run", run)));
    }

    private void sendHelpLines(CommandSender sender, String root, String... keys) {
        Map<String, ?> replacements = Map.of("root", root);
        for (String key : keys) {
            sendHelpLine(sender, messages.message(key, replacements));
        }
    }

    private void sendHelpLine(CommandSender sender, String line) {
        messages.sendComponent(sender, messages.render(line));
    }

    private void sendHelpFooter(CommandSender sender) {
        sendHelpLine(sender, messages.message("command.help_footer"));
    }

    private static String describePosition(DummySession session) {
        if (session.link() == null || !session.link().hasPose()) {
            return "-";
        }
        double[] pose = session.link().pose();
        return String.format(Locale.ROOT, "%.1f,%.1f,%.1f", pose[0], pose[1], pose[2]);
    }

    private static String joinArgs(String[] args, int fromIndex) {
        StringBuilder text = new StringBuilder(64);
        for (int index = fromIndex; index < args.length; index++) {
            if (text.length() > 0) {
                text.append(' ');
            }
            text.append(args[index]);
        }
        return text.toString();
    }

    private static Collection<String> prefixFilter(Collection<String> options, String prefix) {
        return CommandTabHelper.filterByPrefix(options, prefix);
    }

    private Player resolveDummyPlayer(String name) {
        if (manager.find(name) == null) {
            return null;
        }
        return Bukkit.getPlayerExact(name);
    }

    private static Collection<String> materialNames() {
        List<String> names = new ArrayList<>();
        for (Material material : Material.values()) {
            names.add(material.name());
        }
        return names;
    }

    private static String formatNumber(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private Collection<String> dummyNames(String[] args) {
        if (args.length != 2) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        for (DummySession session : manager.all()) {
            names.add(session.name());
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return prefixFilter(names, args[1]);
    }
}
