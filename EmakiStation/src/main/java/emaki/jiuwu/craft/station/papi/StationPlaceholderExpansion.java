package emaki.jiuwu.craft.station.papi;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.math.Numbers;
import emaki.jiuwu.craft.corelib.api.placeholder.AbstractEmakiPlaceholderExpansion;
import emaki.jiuwu.craft.station.EmakiStationPlugin;
import emaki.jiuwu.craft.station.api.model.QueueEntryState;
import emaki.jiuwu.craft.station.definition.StationDefinition;
import emaki.jiuwu.craft.station.queue.CraftQueue;
import emaki.jiuwu.craft.station.queue.PlayerQueues;
import emaki.jiuwu.craft.station.queue.QueueCapacity;
import emaki.jiuwu.craft.station.queue.QueueEntry;
import emaki.jiuwu.craft.station.queue.QueueService;
import emaki.jiuwu.craft.station.queue.QueueUnlockService;

public final class StationPlaceholderExpansion extends AbstractEmakiPlaceholderExpansion {

    private static final String QUEUE_SIZE = "queue_size";
    private static final String QUEUE_MAX = "queue_max";
    private static final String UNLOCKED_SLOTS = "unlocked_slots";
    private static final String QUEUE_PREFIX = "queue_";

    private final EmakiStationPlugin plugin;

    public StationPlaceholderExpansion(EmakiStationPlugin plugin) {
        super(plugin);
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "emakistation";
    }

    @Override
    public String getAuthor() {
        return "JiuWu";
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        if (params == null || player == null || player.getUniqueId() == null) {
            return "";
        }
        String lower = params.toLowerCase(Locale.ROOT);
        StationDefinition station = resolveStation(lower);
        if (station == null) {
            return "";
        }
        Player online = player.getPlayer();
        if (online == null || !online.isOnline()) {
            return "";
        }
        UUID playerId = online.getUniqueId();
        String remainder = lower.substring(station.id().length() + 1);
        return switch (remainder) {
            case QUEUE_SIZE -> String.valueOf(entries(playerId, station).size());
            case QUEUE_MAX -> String.valueOf(QueueCapacity.effectiveLength(online, station, purchased(playerId, station)));
            case UNLOCKED_SLOTS -> String.valueOf(purchased(playerId, station));
            default -> remainder.startsWith(QUEUE_PREFIX)
                    ? entry(playerId, station, remainder.substring(QUEUE_PREFIX.length()))
                    : "";
        };
    }

    private StationDefinition resolveStation(String lower) {
        StationDefinition resolved = null;
        for (StationDefinition candidate : plugin.registry().stations()) {
            String id = candidate.id().toLowerCase(Locale.ROOT);
            if (lower.startsWith(id + "_") && (resolved == null || id.length() > resolved.id().length())) {
                resolved = candidate;
            }
        }
        return resolved;
    }

    private String entry(UUID playerId, StationDefinition station, String payload) {
        List<QueueEntry> entries = entries(playerId, station);
        int separator = payload.indexOf('_');
        if (separator <= 0) {
            return "";
        }
        Integer position = Numbers.tryParseInt(payload.substring(0, separator), null);
        if (position == null || position <= 0 || position > entries.size()) {
            return "";
        }
        QueueEntry entry = entries.get(position - 1);
        String field = payload.substring(separator + 1);
        long now = System.currentTimeMillis();
        return switch (field) {
            case "recipe" -> entry.recipeId();
            case "progress" -> progress(entry, station, now);
            case "remaining" -> String.valueOf(remainingSeconds(entry, station, now));
            case "state" -> entry.state().token();
            case "output" -> station.outputRouting().token();
            default -> "";
        };
    }

    private List<QueueEntry> entries(UUID playerId, StationDefinition station) {
        QueueService queueService = plugin.queueService();
        if (queueService == null) {
            return List.of();
        }
        PlayerQueues queues = queueService.cached(playerId);
        CraftQueue queue = queues == null ? null : queues.existingQueue(station.id());
        return queue == null ? List.of() : List.copyOf(queue.entries());
    }

    private int purchased(UUID playerId, StationDefinition station) {
        QueueUnlockService unlockService = plugin.queueUnlockService();
        return unlockService == null ? 0 : unlockService.purchased(playerId, station.id());
    }

    private static long remainingSeconds(QueueEntry entry, StationDefinition station, long now) {
        long remaining = entry.remainingMillis(station.progressMode(), now);
        return remaining <= 0L ? 0L : (remaining + 999L) / 1000L;
    }

    private static String progress(QueueEntry entry, StationDefinition station, long now) {
        if (entry.state() == QueueEntryState.PENDING_CLAIM) {
            return "100";
        }
        long duration = entry.durationMillis();
        if (duration <= 0L) {
            return "0";
        }
        long remaining = entry.remainingMillis(station.progressMode(), now);
        double percent = (double) (duration - remaining) / duration * 100D;
        return String.format(Locale.ROOT, "%.1f", Numbers.clamp(percent, 0D, 100D));
    }
}
