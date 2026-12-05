package emaki.jiuwu.craft.kits.join;

import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.kits.config.AppConfig;
import emaki.jiuwu.craft.kits.model.ClaimResult;
import emaki.jiuwu.craft.kits.model.KitDefinition;
import emaki.jiuwu.craft.kits.model.KitType;
import emaki.jiuwu.craft.kits.service.KitService;
import emaki.jiuwu.craft.kits.store.KitStore;
import emaki.jiuwu.craft.kits.store.StoreKeys;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

public final class InviteCodeService {

    private final MessageService messages;
    private final KitService kits;
    private final KitStore store;
    private final Supplier<AppConfig> config;

    public InviteCodeService(MessageService messages, KitService kits, KitStore store,
                             Supplier<AppConfig> config) {
        this.messages = messages;
        this.kits = kits;
        this.store = store;
        this.config = config;
    }

    public void prompt(Player newcomer, KitDefinition joinKit) {
        long window = joinKit.join().missedWindowSeconds();
        messages.send(newcomer, "join.invite_prompt", Map.of(
                "seconds", window,
                "kit", joinKit.displayName()));
    }

    public void submit(Player player, String raw) {
        KitDefinition joinKit = findJoinKit();
        if (joinKit == null || !joinKit.join().requireInviteCode()) {
            messages.send(player, "join.code_unavailable");
            return;
        }
        String code = raw == null ? "" : raw.trim();
        if ("cancel".equalsIgnoreCase(code) || "取消".equals(code)) {
            cancel(player);
            return;
        }
        if (forgone(player)) {
            messages.send(player, "join.invite_forgone");
            return;
        }
        long window = joinKit.join().missedWindowSeconds();
        if (PlaytimeTracker.reached(player, window)) {
            messages.send(player, "join.missed_window", Map.of("seconds", window));
            return;
        }
        boolean bound = store.read(s -> s.inviteBinds().containsKey(player.getUniqueId()));
        if (bound) {
            messages.send(player, "join.already_bound");
            return;
        }
        UUID inviterId = resolveInviter(code, joinKit.join().inviteCodeType());
        if (inviterId == null) {
            messages.send(player, "join.invalid_invite_code", Map.of("code", code));
            return;
        }
        if (inviterId.equals(player.getUniqueId())) {
            messages.send(player, "join.invite_self");
            return;
        }
        ClaimResult result = kits.bindFromJoin(player, inviterId);
        if (!result.success()) {
            messages.send(player, result.reasonKey());
            return;
        }
        messages.send(player, "join.invite_accepted");
    }

    public void cancel(Player player) {
        if (store.claimOnce(forgoneKey(player), () -> {})) {
            messages.send(player, "join.invite_cancelled");
        } else {
            messages.send(player, "join.invite_forgone");
        }
    }

    private boolean forgone(Player player) {
        String key = forgoneKey(player);
        return store.read(s -> s.idempotencyKeys().contains(key));
    }

    private String forgoneKey(Player player) {
        return StoreKeys.claim("invite_code", player.getUniqueId(), "forgone");
    }

    private KitDefinition findJoinKit() {
        for (KitDefinition def : config.get().kits().values()) {
            if (def.type() == KitType.JOIN && def.enabled()) {
                return def;
            }
        }
        return null;
    }

    private UUID resolveInviter(String raw, String codeType) {
        if ("name".equalsIgnoreCase(codeType)) {
            OfflinePlayer offline = Bukkit.getOfflinePlayer(raw);
            return offline.hasPlayedBefore() ? offline.getUniqueId() : null;
        }
        try {
            return UUID.fromString(raw.toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
