package emaki.jiuwu.craft.dungeon.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.service.MessageService;
import emaki.jiuwu.craft.dungeon.challenge.ChallengeService;
import emaki.jiuwu.craft.dungeon.config.AppConfig;
import emaki.jiuwu.craft.dungeon.party.Party;
import emaki.jiuwu.craft.dungeon.party.PartyService;
import emaki.jiuwu.craft.dungeon.world.TemplateRepository;

public final class PartyCommandSupport {

    static final List<String> PARTY_SUBS = List.of(
            "create", "invite", "accept", "deny", "kick", "leave", "disband", "chat"
    );
    static final List<String> RECRUIT_SUBS = List.of("open", "close", "list", "join");

    private final MessageService messages;
    private final ChallengeService challenge;
    private final PartyService parties;
    private final TemplateRepository templates;
    private final Supplier<AppConfig> config;
    private final Map<Integer, RecruitEntry> recruits = new ConcurrentHashMap<>();
    private int nextRecruitId = 1;

    public PartyCommandSupport(MessageService messages, ChallengeService challenge,
            PartyService parties, TemplateRepository templates, Supplier<AppConfig> config) {
        this.messages = messages;
        this.challenge = challenge;
        this.parties = parties;
        this.templates = templates;
        this.config = config;
    }

    void routeParty(Player player, String[] args) {
        if (args.length < 2) {
            messages.send(player, "command.party.usage");
            return;
        }
        String sub = Texts.lower(args[1]);
        switch (sub) {
            case "create" -> sendPartyResult(player, parties.create(player));
            case "invite" -> routePartyInvite(player, args);
            case "accept" -> sendPartyResult(player, parties.accept(player));
            case "deny" -> sendPartyResult(player, parties.deny(player));
            case "kick" -> routePartyKick(player, args);
            case "leave" -> {
                Party party = parties.partyOf(player.getUniqueId());
                UUID partyId = party == null ? null : party.id();
                sendPartyResult(player, parties.leave(player));
                if (partyId != null) {
                    challenge.onPartyChanged(partyId);
                }
            }
            case "disband" -> sendPartyResult(player, parties.disband(player));
            case "chat" -> {
                boolean enabled = parties.toggleChatChannel(player);
                messages.send(player, enabled ? "party.chat_enabled" : "party.chat_disabled");
            }
            default -> messages.send(player, "command.party.usage");
        }
    }

    void routeRecruit(Player player, String[] args) {
        if (args.length < 2) {
            messages.send(player, "command.recruit.usage");
            return;
        }
        switch (Texts.lower(args[1])) {
            case "open" -> {
                if (args.length < 3 || Texts.isBlank(args[2])) {
                    messages.send(player, "command.recruit.usage");
                    return;
                }
                openRecruit(player, args[2], args.length >= 4 ? args[3] : null);
            }
            case "close" -> closeRecruit(player);
            case "list" -> listRecruits(player);
            case "join" -> {
                if (args.length < 3 || Texts.isBlank(args[2])) {
                    messages.send(player, "command.recruit.usage");
                    return;
                }
                int id;
                try {
                    id = Integer.parseInt(args[2]);
                } catch (NumberFormatException exception) {
                    messages.send(player, "command.recruit.usage");
                    return;
                }
                joinRecruit(player, id);
            }
            default -> messages.send(player, "command.recruit.usage");
        }
    }

    private void routePartyInvite(Player player, String[] args) {
        if (args.length < 3 || Texts.isBlank(args[2])) {
            messages.send(player, "command.party.usage");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[2]);
        if (target == null) {
            messages.send(player, "party.result.invalid_target", Map.of("player", args[2]));
            return;
        }
        PartyService.InviteResult result = parties.invite(player, target.getUniqueId());
        if (result == PartyService.InviteResult.OK) {
            messages.send(player, "party.invite_sent", Map.of("player", target.getName()));
            messages.send(target, "party.invite_received", Map.of("player", player.getName()));
            return;
        }
        sendPartyResult(player, result);
    }

    private void routePartyKick(Player player, String[] args) {
        if (args.length < 3 || Texts.isBlank(args[2])) {
            messages.send(player, "command.party.usage");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[2]);
        UUID targetId = target != null ? target.getUniqueId() : parseUuid(args[2]);
        if (targetId == null) {
            messages.send(player, "party.result.invalid_target", Map.of("player", args[2]));
            return;
        }
        sendPartyResult(player, parties.kick(player, targetId));
    }

    private void sendPartyResult(Player player, PartyService.InviteResult result) {
        if (result == PartyService.InviteResult.OK) {
            return;
        }
        String key = "party.result." + Texts.lower(result.name());
        messages.send(player, key, Map.of());
    }

    private UUID parseUuid(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    void openRecruit(Player leader, String dungeonId, String difficulty) {
        if (!enabled()) {
            messages.send(leader, "match.disabled", Map.of());
            return;
        }
        if (!templates.discoverDungeons().contains(dungeonId)) {
            messages.send(leader, "match.dungeon_missing", Map.of("dungeon", dungeonId));
            return;
        }
        Party party = parties.partyOf(leader.getUniqueId());
        if (party != null && !party.isLeader(leader.getUniqueId())) {
            messages.send(leader, "match.not_leader", Map.of());
            return;
        }
        if (party == null) {
            PartyService.InviteResult created = parties.create(leader);
            if (created != PartyService.InviteResult.OK) {
                messages.send(leader, "match.party_error", Map.of("code", created.name()));
                return;
            }
            party = parties.partyOf(leader.getUniqueId());
        }
        if (party == null) {
            messages.send(leader, "match.party_error", Map.of("code", "PARTY_MISSING"));
            return;
        }
        removeRecruitOf(leader.getUniqueId());
        int id = nextRecruitId++;
        long ttl = ttlMillis();
        long expiresAt = ttl <= 0L ? Long.MAX_VALUE : System.currentTimeMillis() + ttl;
        String resolved = difficulty == null || difficulty.isBlank()
                ? "normal" : difficulty.trim();
        recruits.put(id, new RecruitEntry(id, leader.getUniqueId(), party.id(),
                dungeonId, resolved, expiresAt));
        messages.send(leader, "match.recruit_opened", Map.of(
                "id", String.valueOf(id), "dungeon", dungeonId,
                "difficulty", resolved, "size", String.valueOf(party.size()),
                "target", String.valueOf(targetSize())));
    }

    void closeRecruit(Player leader) {
        if (removeRecruitOf(leader.getUniqueId())) {
            messages.send(leader, "match.recruit_closed", Map.of());
        } else {
            messages.send(leader, "match.recruit_none", Map.of());
        }
    }

    List<Integer> recruitIds() {
        List<Integer> ids = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (RecruitEntry entry : recruits.values()) {
            if (entry.expiresAt() > now) {
                ids.add(entry.id());
            }
        }
        ids.sort(Integer::compare);
        return ids;
    }

    List<String> recruitIdStrings() {
        List<String> ids = new ArrayList<>();
        for (int id : recruitIds()) {
            ids.add(String.valueOf(id));
        }
        return ids;
    }

    void listRecruits(CommandSender sender) {
        List<RecruitEntry> entries = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (RecruitEntry entry : recruits.values()) {
            if (entry.expiresAt() > now) {
                entries.add(entry);
            }
        }
        entries.sort((a, b) -> Integer.compare(a.id(), b.id()));
        if (entries.isEmpty()) {
            messages.send(sender, "match.recruit_empty", Map.of());
            return;
        }
        messages.send(sender, "match.recruit_header", Map.of("count", String.valueOf(entries.size())));
        for (RecruitEntry entry : entries) {
            Player leader = Bukkit.getPlayer(entry.leaderId());
            String name = leader == null ? "-" : leader.getName();
            Party party = parties.partyById(entry.partyId());
            int size = party == null ? 0 : party.size();
            messages.send(sender, "match.recruit_entry", Map.of(
                    "id", String.valueOf(entry.id()),
                    "leader", name,
                    "dungeon", entry.dungeonId(),
                    "difficulty", entry.difficulty(),
                    "size", String.valueOf(size),
                    "target", String.valueOf(targetSize())));
        }
    }

    void joinRecruit(Player player, int id) {
        if (!enabled()) {
            messages.send(player, "match.disabled", Map.of());
            return;
        }
        RecruitEntry entry = recruits.get(id);
        if (entry == null || entry.expiresAt() <= System.currentTimeMillis()) {
            recruits.remove(id);
            messages.send(player, "match.recruit_not_found", Map.of("id", String.valueOf(id)));
            return;
        }
        PartyService.InviteResult result = parties.invite(player, entry.leaderId());
        if (result != PartyService.InviteResult.OK) {
            messages.send(player, "match.party_error", Map.of("code", result.name()));
            return;
        }
        if (parties.partyOf(player.getUniqueId()) != null) {
            messages.send(player, "match.recruit_joined", Map.of(
                    "id", String.valueOf(id), "dungeon", entry.dungeonId()));
        } else {
            messages.send(player, "match.recruit_applied", Map.of(
                    "id", String.valueOf(id), "dungeon", entry.dungeonId()));
        }
    }

    private boolean removeRecruitOf(UUID leaderId) {
        for (Map.Entry<Integer, RecruitEntry> entry : recruits.entrySet()) {
            if (entry.getValue().leaderId().equals(leaderId)) {
                recruits.remove(entry.getKey());
                return true;
            }
        }
        return false;
    }

    private boolean enabled() {
        AppConfig current = config.get();
        return current != null && current.matchmakingEnabled();
    }

    private int targetSize() {
        AppConfig current = config.get();
        int max = current == null ? 4 : current.partyMaxSize();
        int configured = current == null ? 4 : current.matchmakingTargetSize();
        if (configured < 2) {
            configured = max;
        }
        return Math.max(2, Math.min(configured, Math.max(2, max)));
    }

    private long ttlMillis() {
        AppConfig current = config.get();
        int seconds = current == null ? 300 : current.matchmakingRecruitTtlSeconds();
        return seconds <= 0 ? 0L : seconds * 1000L;
    }

    void sendPartyHelp(CommandSender sender, String root, List<String> path) {
        if (path.size() >= 2) {
            String tail = Texts.lower(path.get(1));
            if ("invite".equals(tail)) {
                sendValueHelp(sender, root, "command.help_party_invite_header",
                        "command.help_value_desc_party_invite", "party invite", onlinePlayerNames());
                return;
            }
            if ("kick".equals(tail)) {
                sendValueHelp(sender, root, "command.help_party_kick_header",
                        "command.help_value_desc_party_kick", "party kick", onlinePlayerNames());
                return;
            }
        }
        sendHelpLines(sender, root, "command.help_party_header",
                "command.help_party_entry_create", "command.help_party_entry_invite",
                "command.help_party_entry_accept", "command.help_party_entry_deny",
                "command.help_party_entry_kick", "command.help_party_entry_leave",
                "command.help_party_entry_disband", "command.help_party_entry_chat");
        sendHelpFooter(sender);
    }

    void sendRecruitHelp(CommandSender sender, String root, List<String> path) {
        if (path.size() >= 2) {
            String tail = Texts.lower(path.get(1));
            if ("open".equals(tail)) {
                sendValueHelp(sender, root, "command.help_recruit_open_header",
                        "command.help_value_desc_recruit_open", "recruit open", templates.discoverDungeons());
                return;
            }
            if ("join".equals(tail)) {
                sendValueHelp(sender, root, "command.help_recruit_join_header",
                        "command.help_value_desc_recruit_join", "recruit join", recruitIdStrings());
                return;
            }
        }
        sendHelpLines(sender, root, "command.help_recruit_header",
                "command.help_recruit_entry_open", "command.help_recruit_entry_close",
                "command.help_recruit_entry_list", "command.help_recruit_entry_join");
        sendHelpFooter(sender);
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

    private List<String> onlinePlayerNames() {
        List<String> names = new ArrayList<>();
        for (Player online : Bukkit.getOnlinePlayers()) {
            names.add(online.getName());
        }
        names.sort(String::compareTo);
        return names;
    }

    private record RecruitEntry(int id, UUID leaderId, UUID partyId,
            String dungeonId, String difficulty, long expiresAt) {
    }
}
