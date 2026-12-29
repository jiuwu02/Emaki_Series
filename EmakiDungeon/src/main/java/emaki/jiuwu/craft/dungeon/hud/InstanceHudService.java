package emaki.jiuwu.craft.dungeon.hud;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

import net.kyori.adventure.text.Component;

import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.placeholder.PlaceholderRenderer;
import emaki.jiuwu.craft.dungeon.config.DungeonConfig;
import emaki.jiuwu.craft.dungeon.instance.DungeonInstance;
import emaki.jiuwu.craft.dungeon.instance.InstanceState;
import emaki.jiuwu.craft.dungeon.orchestration.InstanceRegistry;

public final class InstanceHudService {

    private static final long TICK_PERIOD = 20L;
    private static final String OBJECTIVE_NAME = "emd_hud";

    private final Plugin plugin;
    private final EmakiScheduling dispatcher;
    private final InstanceRegistry registry;
    private final Function<String, DungeonConfig> configOf;
    private final LanguageAccess lang;
    private final Map<String, BossBar> bars = new ConcurrentHashMap<>();
    private final Map<UUID, Scoreboard> boards = new ConcurrentHashMap<>();
    private final Map<UUID, ScoreboardSnapshot> scoreboardSnapshots = new ConcurrentHashMap<>();
    private TaskToken tickTask = TaskToken.UNAVAILABLE;

    public InstanceHudService(Plugin plugin, EmakiScheduling dispatcher,
            InstanceRegistry registry, Function<String, DungeonConfig> configOf,
            LanguageAccess lang) {
        this.plugin = plugin;
        this.dispatcher = dispatcher;
        this.registry = registry;
        this.configOf = configOf;
        this.lang = lang;
    }

    public void start() {
        tickTask = dispatcher.runGlobalTimer(plugin, this::tick, TICK_PERIOD, TICK_PERIOD);
    }

    public void shutdown() {
        tickTask.cancel();
        tickTask = TaskToken.UNAVAILABLE;
        for (BossBar bar : bars.values()) {
            bar.removeAll();
        }
        bars.clear();
        for (UUID playerId : List.copyOf(boards.keySet())) {
            restoreScoreboard(playerId, boards.get(playerId));
        }
        boards.clear();
        scoreboardSnapshots.clear();
    }

    private void tick() {
        Set<String> activeBars = new HashSet<>();
        Set<UUID> activeBoards = new HashSet<>();
        for (DungeonInstance instance : registry.all()) {
            InstanceState state = instance.state();
            if (state == InstanceState.DISPOSING || state == InstanceState.DISPOSED) {
                continue;
            }
            DungeonConfig config = configOf.apply(instance.dungeonId());
            if (config == null || !config.hudEnabled()) {
                continue;
            }
            World world = Bukkit.getWorld(instance.instanceId());
            if (world == null) {
                continue;
            }
            List<Player> players = playersIn(world);
            if (players.isEmpty()) {
                continue;
            }
            if ("scoreboard".equals(config.hudChannel())) {
                for (Player player : players) {
                    activeBoards.add(player.getUniqueId());
                    updateScoreboard(instance, player);
                }
            } else {
                activeBars.add(instance.instanceId());
                updateBossBar(instance, players);
            }
        }
        for (String instanceId : List.copyOf(bars.keySet())) {
            if (!activeBars.contains(instanceId)) {
                BossBar bar = bars.remove(instanceId);
                if (bar != null) {
                    bar.removeAll();
                }
            }
        }
        for (UUID playerId : List.copyOf(boards.keySet())) {
            if (!activeBoards.contains(playerId)) {
                Scoreboard board = boards.get(playerId);
                restoreScoreboard(playerId, board);
                boards.remove(playerId);
                scoreboardSnapshots.remove(playerId);
            }
        }
    }

    private List<Player> playersIn(World world) {
        List<Player> players = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (world.equals(player.getWorld())) {
                players.add(player);
            }
        }
        return players;
    }

    private void updateBossBar(DungeonInstance instance, List<Player> players) {
        String title = render(instance, players.get(0), lang.getMessage("hud.bossbar_title"));
        BossBar bar = bars.get(instance.instanceId());
        if (bar == null) {
            bar = Bukkit.createBossBar(MiniMessages.plainText(title), BarColor.BLUE, BarStyle.SOLID);
            bar.setProgress(1.0D);
            bars.put(instance.instanceId(), bar);
        } else {
            String plainTitle = MiniMessages.plainText(title);
            if (!plainTitle.equals(bar.getTitle())) {
                bar.setTitle(plainTitle);
            }
        }
        List<Player> attached = List.copyOf(bar.getPlayers());
        for (Player player : attached) {
            if (!players.contains(player)) {
                bar.removePlayer(player);
            }
        }
        for (Player player : players) {
            if (!attached.contains(player)) {
                bar.addPlayer(player);
            }
        }
    }

    private void updateScoreboard(DungeonInstance instance, Player player) {
        String title = render(instance, player, lang.getMessage("hud.scoreboard_title"));
        List<String> lines = new ArrayList<>();
        for (String template : Texts.asStringList(lang.getValue("hud.scoreboard_lines"))) {
            lines.add(render(instance, player, template));
        }
        Scoreboard board = boards.get(player.getUniqueId());
        boolean fresh = false;
        if (board == null) {
            Scoreboard created = Bukkit.getScoreboardManager().getNewScoreboard();
            Objective objective = created.registerNewObjective(
                    OBJECTIVE_NAME, Criteria.DUMMY, MiniMessages.parse(title));
            objective.setDisplaySlot(DisplaySlot.SIDEBAR);
            boards.put(player.getUniqueId(), created);
            board = created;
            fresh = true;
        }
        Objective objective = board.getObjective(OBJECTIVE_NAME);
        if (objective == null) {
            return;
        }
        ScoreboardSnapshot previous = scoreboardSnapshots.get(player.getUniqueId());
        if (previous != null && previous.board() == board
                && previous.title().equals(title)
                && previous.lines().equals(lines)
                && objective.displayName().equals(previous.titleComponent())
                && scoreboardMatches(objective, board, previous.expectedScores())) {
            if (fresh || player.getScoreboard() != board) {
                bindScoreboard(player, board);
            }
            return;
        }
        Component titleComponent = previous != null && previous.board() == board
                && previous.title().equals(title)
                ? previous.titleComponent()
                : MiniMessages.parse(title);
        if (!objective.displayName().equals(titleComponent)) {
            objective.displayName(titleComponent);
        }
        Map<String, Integer> expectedScores = expectedScores(lines);
        applyScoreboardLines(objective, board, expectedScores);
        scoreboardSnapshots.put(player.getUniqueId(), new ScoreboardSnapshot(
                board, title, List.copyOf(lines), titleComponent, Map.copyOf(expectedScores)));
        if (fresh || player.getScoreboard() != board) {
            bindScoreboard(player, board);
        }
    }

    private void bindScoreboard(Player player, Scoreboard board) {
        dispatcher.runForEntity(plugin, player, () -> {
            if (!player.isOnline() || boards.get(player.getUniqueId()) != board) {
                return;
            }
            if (player.getScoreboard() != board) {
                player.setScoreboard(board);
            }
        }, () -> {
        });
    }

    private void applyScoreboardLines(Objective objective, Scoreboard board, Map<String, Integer> expectedScores) {
        for (String entry : new ArrayList<>(board.getEntries())) {
            board.resetScores(entry);
        }
        for (Map.Entry<String, Integer> entry : expectedScores.entrySet()) {
            objective.getScore(entry.getKey()).setScore(entry.getValue());
        }
    }

    private Map<String, Integer> expectedScores(List<String> lines) {
        Map<String, Integer> expected = new LinkedHashMap<>();
        int score = lines.size();
        for (String line : lines) {
            expected.put(MiniMessages.plainText(line), score--);
        }
        return expected;
    }

    private boolean scoreboardMatches(Objective objective, Scoreboard board, Map<String, Integer> expectedScores) {
        if (!board.getEntries().equals(expectedScores.keySet())) {
            return false;
        }
        for (Map.Entry<String, Integer> entry : expectedScores.entrySet()) {
            if (objective.getScore(entry.getKey()).getScore() != entry.getValue()) {
                return false;
            }
        }
        return true;
    }

    private record ScoreboardSnapshot(Scoreboard board, String title, List<String> lines,
            Component titleComponent, Map<String, Integer> expectedScores) {
    }

    private String render(DungeonInstance instance, Player viewer, String template) {
        String internal = Texts.formatTemplate(template, Map.of(
                "dungeon", instance.dungeonId(),
                "difficulty", instance.difficulty(),
                "type", instance.type()));
        return PlaceholderRenderer.renderPapi(viewer, internal, null, "dungeon.hud");
    }

    private void restoreScoreboard(UUID playerId, Scoreboard board) {
        Player player = Bukkit.getPlayer(playerId);
        if (player == null) {
            return;
        }
        dispatcher.runForEntity(plugin, player, () -> {
            if (player.isOnline() && (board == null || player.getScoreboard() == board)) {
                player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
            }
        }, () -> {
        });
    }
}
