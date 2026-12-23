package emaki.jiuwu.craft.dungeon.team;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.dungeon.chat.ChatBackendRegistry;
import emaki.jiuwu.craft.dungeon.party.PartyResult;
import emaki.jiuwu.craft.dungeon.party.PartyService;
import emaki.jiuwu.craft.dungeon.party.PartyView;

public final class TeamAccess {

    private static volatile PartyService parties;
    private static volatile TeamBackend backend = new BuiltinTeamBackend(null);
    private static volatile boolean externalTeam;
    private static volatile boolean chatExternal;

    private TeamAccess() {
    }

    public static void bindPartyService(PartyService service) {
        parties = service;
    }

    public static void configure(String teamPlugin, String chatPlugin, MessageAccess messages) {
        String teamId = TeamBackendRegistry.normalize(teamPlugin);
        externalTeam = TeamBackendRegistry.isExternal(teamId);
        backend = TeamBackendRegistry.create(teamId, parties, messages);
        chatExternal = resolveChatBackend(chatPlugin, messages);
    }

    private static boolean resolveChatBackend(String choice, MessageAccess messages) {
        String normalized = ChatBackendRegistry.normalize(choice);
        if (!ChatBackendRegistry.isExternal(normalized)) {
            return false;
        }
        if (!ChatBackendRegistry.pluginRunning(normalized)) {
            ChatBackendRegistry.warnFallback(messages, normalized);
            return false;
        }
        return true;
    }

    public static String backendId() {
        return backend.id();
    }

    public static boolean builtinTeam() {
        return BuiltinTeamBackend.ID.equals(backend.id());
    }

    public static boolean available() {
        return externalTeam;
    }

    public static boolean chatExternal() {
        return chatExternal;
    }

    public static boolean capabilityGap(String capability) {
        return backend.capabilityGap(capability);
    }

    public static PartyView of(UUID playerId) {
        return backend.of(playerId);
    }

    public static PartyView byId(UUID teamId) {
        return backend.byId(teamId);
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
        return backend.createTeam(leaderId, baseName);
    }

    public static PartyResult invite(UUID actorId, UUID targetId) {
        return backend.invite(actorId, targetId);
    }

    public static PartyResult kick(UUID callerId, UUID targetId) {
        return backend.kick(callerId, targetId);
    }

    public static PartyResult forceAddMember(UUID teamId, UUID playerId, String playerName) {
        return backend.forceAddMember(teamId, playerId, playerName);
    }

    public static PartyResult forceDisband(UUID teamId) {
        return backend.forceDisband(teamId);
    }

    public static boolean toggleChatChannel(Player player) {
        if (available() || chatExternal) {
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

    public static void shutdown() {
        TeamBackend current = backend;
        backend = new BuiltinTeamBackend(null);
        externalTeam = false;
        chatExternal = false;
        current.close();
    }
}
