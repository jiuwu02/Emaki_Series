package emaki.jiuwu.craft.chat.mute;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.chat.audit.AuditService;
import emaki.jiuwu.craft.chat.config.AppConfig;
import emaki.jiuwu.craft.chat.config.DurationParser;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;

public final class MuteService {

    private final MuteStore store;
    private final AuditService audit;
    private final MessageAccess messages;
    private final Supplier<AppConfig> config;

    public MuteService(MuteStore store, AuditService audit, MessageAccess messages, Supplier<AppConfig> config) {
        this.store = store;
        this.audit = audit;
        this.messages = messages;
        this.config = config;
    }

    public Optional<String> mute(UUID playerId, String playerName, String scopeType, String scopeChannel,
            long durationSeconds, String reason, UUID issuerId, String issuerName) {
        long max = config.get().mute().maxDurationSeconds();
        if (durationSeconds > 0 && max > 0 && durationSeconds > max) {
            return Optional.of("禁言时长超出上限 " + DurationParser.format(max));
        }
        long now = System.currentTimeMillis();
        long expiresAt = durationSeconds <= 0 ? 0 : now + durationSeconds * 1000;
        MuteRecord record = new MuteRecord(UUID.randomUUID().toString(), playerId,
                playerName,
                "channel".equals(scopeType) ? "channel" : "global",
                "channel".equals(scopeType) ? scopeChannel : "",
                issuerId, issuerName, now, expiresAt, reason);
        store.put(record);
        String scopeLabel = scopeLabel(record);
        String durationLabel = record.permanent() ? "perm" : DurationParser.format(durationSeconds);
        audit.logL1("mute.apply", issuerName == null ? "system" : issuerName, playerId.toString(),
                scopeLabel + " | " + durationLabel + " | " + displayReason(reason));
        notifyTarget(playerId, "mute.notify_target", Map.of(
                "issuer", issuerName == null ? "系统" : issuerName,
                "scope", scopeLabel,
                "duration", durationLabel,
                "reason", displayReason(reason)));
        notifyModerators("mute.notify_mod_action", Map.of(
                "issuer", issuerName == null ? "系统" : issuerName,
                "action", "禁言",
                "player", playerName == null ? playerId.toString() : playerName,
                "scope", scopeLabel,
                "duration", durationLabel,
                "reason", displayReason(reason)));
        return Optional.empty();
    }

    public Optional<String> unmute(UUID playerId, String playerName, String scopeKey,
            UUID issuerId, String issuerName) {
        List<MuteRecord> removed = new ArrayList<>();
        if (scopeKey == null) {
            for (String key : List.copyOf(store.recordsOf(playerId).keySet())) {
                MuteRecord record = store.remove(playerId, key);
                if (record != null) {
                    removed.add(record);
                }
            }
        } else {
            MuteRecord record = store.remove(playerId, scopeKey);
            if (record != null) {
                removed.add(record);
            }
        }
        if (removed.isEmpty()) {
            return Optional.of("该玩家在指定范围内没有生效中的禁言");
        }
        for (MuteRecord record : removed) {
            String scopeLabel = scopeLabel(record);
            audit.logL1("mute.release", issuerName == null ? "system" : issuerName, playerId.toString(),
                    scopeLabel + " | " + displayReason(record.reason()));
            notifyTarget(playerId, "mute.notify_released", Map.of("scope", scopeLabel));
        }
        notifyModerators("mute.notify_mod_action", Map.of(
                "issuer", issuerName == null ? "系统" : issuerName,
                "action", "解除禁言",
                "player", playerName == null ? playerId.toString() : playerName,
                "scope", scopeKey == null ? "全部" : scopeKey,
                "duration", "-",
                "reason", "-"));
        return Optional.empty();
    }

    public Optional<MuteRecord> activeMute(UUID playerId, String channel) {
        long now = System.currentTimeMillis();
        Map<String, MuteRecord> byScope = store.recordsOf(playerId);
        MuteRecord global = byScope.get("global");
        if (global != null && !global.expiredAt(now)) {
            return Optional.of(global);
        }
        if (channel != null) {
            MuteRecord channelMute = byScope.get("channel:" + channel);
            if (channelMute != null && !channelMute.expiredAt(now)) {
                return Optional.of(channelMute);
            }
        }
        return Optional.empty();
    }

    public List<MuteRecord> query(UUID playerId, String scopeType) {
        List<MuteRecord> source = playerId == null
                ? store.allRecords()
                : List.copyOf(store.recordsOf(playerId).values());
        if (scopeType == null) {
            return source;
        }
        List<MuteRecord> result = new ArrayList<>();
        for (MuteRecord record : source) {
            if (record.scopeType().equalsIgnoreCase(scopeType)) {
                result.add(record);
            }
        }
        return result;
    }

    public int sweepExpired() {
        long now = System.currentTimeMillis();
        int released = 0;
        for (MuteRecord record : store.allRecords()) {
            if (!record.expiredAt(now)) {
                continue;
            }
            MuteRecord removed = store.remove(record.playerId(), record.scopeKey());
            if (removed == null) {
                continue;
            }
            released++;
            String scopeLabel = scopeLabel(removed);
            audit.logL1("mute.expire", "system", removed.playerId().toString(),
                    scopeLabel + " | " + displayReason(removed.reason()));
            notifyTarget(removed.playerId(), "mute.notify_expired", Map.of("scope", scopeLabel));
        }
        return released;
    }

    public String remaining(MuteRecord record) {
        return record.remaining(System.currentTimeMillis());
    }

    private String scopeLabel(MuteRecord record) {
        return "channel".equals(record.scopeType()) ? "频道 " + record.scopeChannel() : "全局";
    }

    private static String displayReason(String reason) {
        return reason == null || reason.isBlank() ? "-" : reason;
    }

    private void notifyTarget(UUID playerId, String key, Map<String, String> params) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getUniqueId().equals(playerId)) {
                messages.send(player, LogTag.CHAT, key, params);
                return;
            }
        }
    }

    private void notifyModerators(String key, Map<String, String> params) {
        if (!config.get().notifySection().moderation()) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.hasPermission("emakichat.mod.notify")) {
                messages.send(player, LogTag.CHAT, key, params);
            }
        }
    }
}
