package emaki.jiuwu.craft.dummy.command;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.dummy.scenario.ScenarioDefinition;
import emaki.jiuwu.craft.dummy.scenario.ScenarioEngine;
import emaki.jiuwu.craft.dummy.scenario.ScenarioRunner;
import emaki.jiuwu.craft.dummy.session.DummyManager;
import emaki.jiuwu.craft.dummy.session.DummySession;
import emaki.jiuwu.craft.dummy.transport.TransportEndpoint;
import emaki.jiuwu.craft.corelib.api.command.CommandKeys;
import emaki.jiuwu.craft.corelib.api.command.CommandTabHelper;

public final class DummyCommandRouter {

    private static final List<String> SUB_COMMANDS = List.of(
            "help", "join", "leave", "say", "cmd", "walk", "look", "interact", "attack",
            "click", "teleport", "exp", "inv", "list", "scenario", "stop-all");
    private static final List<String> SCENARIO_ACTIONS = List.of("run", "stop");
    private static final String PERMISSION_ADMIN = "emakidummy.admin";

    private final MessageService messages;
    private final DummyManager manager;
    private final ScenarioEngine engine;

    public DummyCommandRouter(MessageService messages, DummyManager manager, ScenarioEngine engine) {
        this.messages = messages;
        this.manager = manager;
        this.engine = engine;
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
            return prefixFilter(subcommands, args.length == 0 ? "" : args[0]);
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if ("click".equals(sub) && args.length == 3) {
            return CommandTabHelper.completeIntRange(args[2], 0, 53);
        }
        if ("inv".equals(sub) && args.length == 3) {
            return prefixFilter(materialNames(), args[2]);
        }
        if (List.of("leave", "say", "cmd", "walk", "look", "interact", "attack", "click",
                "teleport", "exp", "inv").contains(sub)) {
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
        String command = joinArgs(args, 2);
        if (!manager.runCommand(args[1], command)) {
            messages.send(sender, "command.cmd.not_found", Map.of("name", args[1]));
            return;
        }
        messages.send(sender, "command.cmd.sent", Map.of("name", args[1], "command", command));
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
        if (args.length < 2 || args.length == 3 || args.length == 4 || args.length > 5) {
            messages.send(sender, "command.interact.usage");
            return;
        }
        Double x = null;
        Double y = null;
        Double z = null;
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
        DummyManager.InteractOutcome outcome = manager.interact(args[1], x, y, z);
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
                    "command.help_entry_list");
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
