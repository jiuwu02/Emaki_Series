package emaki.jiuwu.craft.dungeon.team;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.corelib.text.LogMessages;
import emaki.jiuwu.craft.dungeon.party.Party;
import emaki.jiuwu.craft.dungeon.party.PartyError;
import emaki.jiuwu.craft.dungeon.party.PartyResult;
import emaki.jiuwu.craft.dungeon.party.PartyService;
import emaki.jiuwu.craft.dungeon.party.PartyView;

public final class TeamAccess {

    private static final int NAME_ATTEMPTS = 5;
    private static final String TEAM_PLUGIN_NAME = "EmakiTeam";

    private static volatile PartyService parties;
    private static volatile boolean useEmakiTeam;
    private static volatile boolean chatExternal;

    private TeamAccess() {
    }

    public static void bindPartyService(PartyService service) {
        parties = service;
    }

    public static void configure(String teamPlugin, String chatPlugin, LogMessages messages) {
        useEmakiTeam = resolveTeamBackend(teamPlugin, messages);
        chatExternal = resolveChatBackend(chatPlugin, messages);
    }

    private static boolean resolveTeamBackend(String choice, LogMessages messages) {
        String normalized = choice == null ? "default" : choice.trim();
        if (normalized.isEmpty() || "default".equalsIgnoreCase(normalized)) {
            return false;
        }
        if (TEAM_PLUGIN_NAME.equalsIgnoreCase(normalized)) {
            if (Bukkit.getPluginManager().getPlugin(TEAM_PLUGIN_NAME) != null) {
                return true;
            }
            warnFallback(messages, "console.team_plugin_fallback", normalized);
            return false;
        }
        warnFallback(messages, "console.team_plugin_fallback", normalized);
        return false;
    }

    private static boolean resolveChatBackend(String choice, LogMessages messages) {
        String normalized = choice == null ? "default" : choice.trim();
        if (normalized.isEmpty() || "default".equalsIgnoreCase(normalized)) {
            return false;
        }
        warnFallback(messages, "console.chat_plugin_fallback", normalized);
        return false;
    }

    private static void warnFallback(LogMessages messages, String key, String name) {
        if (messages != null) {
            messages.warning(LogTag.INTEGRATION, key, Map.of("name", name));
        }
    }

    public static boolean available() {
        return useEmakiTeam;
    }

    public static PartyView of(UUID playerId) {
        if (available()) {
            return TeamIntegration.of(playerId);
        }
        PartyService service = parties;
        return service == null || playerId == null
                ? PartyView.empty() : viewOf(service.partyOf(playerId));
    }

    public static PartyView byId(UUID teamId) {
        if (available()) {
            return TeamIntegration.byId(teamId);
        }
        PartyService service = parties;
        return service == null || teamId == null
                ? PartyView.empty() : viewOf(service.partyById(teamId));
    }

    public static List<UUID> memberIds(PartyView team) {
        List<UUID> ids = new ArrayList<>(team.members().size());
        for (PartyView.Member member : team.members()) {
            ids.add(member.playerId());
        }
        return ids;
    }

    public static String nameOf(PartyView team, UUID playerId) {
        for (PartyView.Member member : team.members()) {
            if (member.playerId().equals(playerId)) {
                return member.name();
            }
        }
        return String.valueOf(playerId);
    }

    public static boolean contains(PartyView team, UUID playerId) {
        for (PartyView.Member member : team.members()) {
            if (member.playerId().equals(playerId)) {
                return true;
            }
        }
        return false;
    }

    public static PartyResult createTeam(UUID leaderId, String baseName) {
        if (available()) {
            PartyResult result = TeamIntegration.createTeam(leaderId, baseName);
            for (int attempt = 2;
                    attempt <= NAME_ATTEMPTS && result.error() == PartyError.NAME_TAKEN;
                    attempt++) {
                result = TeamIntegration.createTeam(leaderId, baseName + "-" + attempt);
            }
            return result;
        }
        PartyService service = parties;
        Player leader = Bukkit.getPlayer(leaderId);
        if (service == null || leader == null) {
            return PartyResult.fail(PartyError.TARGET_OFFLINE);
        }
        return resultOf(service.create(leader), service.partyOf(leaderId));
    }

    public static PartyResult invite(UUID actorId, UUID targetId) {
        if (available()) {
            return TeamIntegration.invite(actorId, targetId);
        }
        PartyService service = parties;
        Player actor = Bukkit.getPlayer(actorId);
        if (service == null || actor == null) {
            return PartyResult.fail(PartyError.TARGET_OFFLINE);
        }
        return resultOf(service.invite(actor, targetId), null);
    }

    public static PartyResult kick(UUID callerId, UUID targetId) {
        if (available()) {
            return TeamIntegration.kick(callerId, targetId);
        }
        PartyService service = parties;
        Player caller = Bukkit.getPlayer(callerId);
        if (service == null || caller == null) {
            return PartyResult.fail(PartyError.TARGET_OFFLINE);
        }
        return resultOf(service.kick(caller, targetId), null);
    }

    public static PartyResult forceAddMember(UUID teamId, UUID playerId, String playerName) {
        if (available()) {
            return TeamIntegration.forceAddMember(teamId, playerId, playerName);
        }
        PartyService service = parties;
        if (service == null) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        return resultOf(service.forceAddMember(teamId, playerId), service.partyById(teamId));
    }

    public static PartyResult forceDisband(UUID teamId) {
        if (available()) {
            return TeamIntegration.forceDisband(teamId);
        }
        PartyService service = parties;
        if (service == null) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        List<UUID> members = service.forceDisband(teamId);
        return members.isEmpty()
                ? PartyResult.fail(PartyError.TEAM_NOT_FOUND)
                : PartyResult.ok();
    }

    public static boolean toggleChatChannel(Player player) {
        if (available()) {
            return false;
        }
        PartyService service = parties;
        return service != null && service.toggleChatChannel(player);
    }

    public static boolean inChatChannel(UUID playerId) {
        if (chatExternal) {
            return false;
        }
        PartyService service = parties;
        return service != null && service.inChatChannel(playerId);
    }

    public static void handleJoin(Player player) {
        if (available()) {
            return;
        }
        PartyService service = parties;
        if (service != null) {
            service.handleJoin(player);
        }
    }

    public static void handleQuit(Player player) {
        if (available()) {
            return;
        }
        PartyService service = parties;
        if (service != null) {
            service.handleQuit(player);
        }
    }

    private static PartyView viewOf(Party party) {
        if (party == null) {
            return PartyView.empty();
        }
        PartyService service = parties;
        List<PartyView.Member> members = new ArrayList<>(party.size());
        for (UUID memberId : party.members()) {
            Player member = Bukkit.getPlayer(memberId);
            members.add(new PartyView.Member(memberId,
                    member == null ? String.valueOf(memberId) : member.getName(), 0L));
        }
        return new PartyView(party.id(), "", party.leaderId(),
                service == null ? 0 : service.maxSize(), members);
    }

    private static PartyResult resultOf(PartyService.InviteResult result, Party party) {
        return result == PartyService.InviteResult.OK
                ? PartyResult.ok(viewOf(party))
                : PartyResult.fail(mapInviteError(result));
    }

    private static PartyError mapInviteError(PartyService.InviteResult result) {
        return switch (result) {
            case ALREADY_IN_PARTY -> PartyError.ALREADY_IN_TEAM;
            case TARGET_IN_PARTY -> PartyError.TARGET_IN_TEAM;
            case TARGET_BUSY -> PartyError.TARGET_BUSY;
            case PARTY_FULL -> PartyError.TEAM_FULL;
            case NOT_LEADER -> PartyError.NOT_LEADER;
            case NOT_IN_PARTY -> PartyError.NOT_IN_TEAM;
            case MODE_DENIED -> PartyError.MODE_DENIED;
            case INVALID_TARGET -> PartyError.TARGET_NOT_FOUND;
            case BUSY_PARTY -> PartyError.PARTY_BUSY;
            default -> PartyError.INTERNAL_ERROR;
        };
    }
}
