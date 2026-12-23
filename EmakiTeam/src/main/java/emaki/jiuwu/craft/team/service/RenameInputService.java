package emaki.jiuwu.craft.team.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.debug.DebugLoggerAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.team.api.Result;

public final class RenameInputService {

    private static final long TIMEOUT_MILLIS = 30_000L;

    private final Plugin plugin;
    private final TeamService teams;
    private final MessageAccess messages;
    private final EmakiScheduling scheduling;
    private final DebugLoggerAccess debug;
    private final Map<UUID, Long> pending = new ConcurrentHashMap<>();

    public RenameInputService(Plugin plugin, TeamService teams, MessageAccess messages,
            EmakiScheduling scheduling, DebugLoggerAccess debug) {
        this.plugin = plugin;
        this.teams = teams;
        this.messages = messages;
        this.scheduling = scheduling;
        this.debug = debug;
    }

    public void capture(UUID player) {
        pending.put(player, System.currentTimeMillis() + TIMEOUT_MILLIS);
        Player online = Bukkit.getPlayer(player);
        if (online != null) {
            messages.send(online, "team.rename_prompt",
                    Map.of("seconds", String.valueOf(TIMEOUT_MILLIS / 1000L)));
        }
    }

    public boolean handleChat(UUID player, String rawText) {
        Long deadline = pending.remove(player);
        if (deadline == null) {
            return false;
        }
        if (System.currentTimeMillis() > deadline) {
            return false;
        }
        String text = rawText == null ? "" : rawText.trim();
        if (text.isEmpty() || "cancel".equalsIgnoreCase(text) || "取消".equals(text)) {
            Player online = Bukkit.getPlayer(player);
            if (online != null) {
                messages.send(online, "team.rename_cancelled", Map.of());
            }
            return true;
        }
        scheduling.runGlobal(plugin, () -> submit(player, text));
        return true;
    }

    public void expireSweep() {
        long now = System.currentTimeMillis();
        List<UUID> overdue = new ArrayList<>();
        for (Map.Entry<UUID, Long> entry : pending.entrySet()) {
            if (now > entry.getValue() && pending.remove(entry.getKey(), entry.getValue())) {
                overdue.add(entry.getKey());
            }
        }
        for (UUID player : overdue) {
            debug.log("team", player, "rename_input_expired", Map.of("player", String.valueOf(player)));
            Player online = Bukkit.getPlayer(player);
            if (online != null) {
                messages.send(online, "team.rename_expired", Map.of());
            }
        }
    }

    private void submit(UUID player, String text) {
        Player online = Bukkit.getPlayer(player);
        String playerName = online == null ? String.valueOf(player) : online.getName();
        debug.log("team", player, "rename_input_captured", Map.of("player", playerName, "input", text));
        Result<Void> result = teams.setDisplayName(player, text);
        if (online == null) {
            return;
        }
        if (result.isSuccess()) {
            messages.send(online, "team.rename_done", Map.of("name", text));
        } else {
            messages.send(online, result.messageKey(), result.args());
        }
    }
}
