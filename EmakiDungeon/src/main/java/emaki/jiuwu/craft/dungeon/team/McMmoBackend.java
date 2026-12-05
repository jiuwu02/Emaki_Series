package emaki.jiuwu.craft.dungeon.team;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.gmail.nossr50.api.PartyAPI;

import emaki.jiuwu.craft.dungeon.party.PartyError;
import emaki.jiuwu.craft.dungeon.party.PartyResult;
import emaki.jiuwu.craft.dungeon.party.PartyView;

final class McMmoBackend implements TeamBackend {

    static final String ID = "mcmmo";

    private static final String GAP_INVITE_READ = "invite_read";
    private static final String GAP_CREATE = "create";
    private static final String GAP_DISBAND = "disband";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean available() {
        return PartyAPI.isPartySystemEnabled();
    }

    @Override
    public PartyView of(UUID playerId) {
        if (playerId == null) {
            return PartyView.empty();
        }
        Player player = Bukkit.getPlayer(playerId);
        if (player == null || !PartyAPI.inParty(player)) {
            return PartyView.empty();
        }
        String name = PartyAPI.getPartyName(player);
        return name == null ? PartyView.empty() : viewOf(name);
    }

    @Override
    public PartyView byId(UUID teamId) {
        if (teamId == null) {
            return PartyView.empty();
        }
        String name = nameOfTeamId(teamId);
        return name == null ? PartyView.empty() : viewOf(name);
    }

    @Override
    public PartyResult createTeam(UUID leaderId, String baseName) {
        return PartyResult.fail(PartyError.NO_PERMISSION);
    }

    @Override
    public PartyResult invite(UUID actorId, UUID targetId) {
        return PartyResult.fail(PartyError.NO_PERMISSION);
    }

    @Override
    public PartyResult kick(UUID callerId, UUID targetId) {
        if (!available()) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        Player caller = Bukkit.getPlayer(callerId);
        Player target = Bukkit.getPlayer(targetId);
        if (caller == null || target == null) {
            return PartyResult.fail(PartyError.TARGET_OFFLINE);
        }
        if (!PartyAPI.inParty(caller) || !PartyAPI.inSameParty(caller, target)) {
            return PartyResult.fail(PartyError.TARGET_NOT_TEAMMATE);
        }
        String name = PartyAPI.getPartyName(caller);
        String leaderName = name == null ? null : PartyAPI.getPartyLeader(name);
        if (leaderName == null || !leaderName.equalsIgnoreCase(caller.getName())) {
            return PartyResult.fail(PartyError.NOT_LEADER);
        }
        PartyAPI.removeFromParty(target);
        return PartyResult.ok();
    }

    @Override
    public PartyResult forceAddMember(UUID teamId, UUID playerId, String playerName) {
        if (!available()) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        String name = nameOfTeamId(teamId);
        if (name == null) {
            return PartyResult.fail(PartyError.TEAM_NOT_FOUND);
        }
        Player player = Bukkit.getPlayer(playerId);
        if (player == null) {
            return PartyResult.fail(PartyError.TARGET_OFFLINE);
        }
        if (PartyAPI.inParty(player)) {
            String current = PartyAPI.getPartyName(player);
            return current != null && current.equalsIgnoreCase(name)
                    ? PartyResult.ok(viewOf(name))
                    : PartyResult.fail(PartyError.ALREADY_IN_TEAM);
        }
        // 三参 addToParty 的 bypassLimit=false 不做满员检查 (对方字节码无 isPartyFull 调用),
        // 而两参版本会检查并按 mcmmo.bypass.partylimit 放行, 这里按同一口径复刻
        if (!player.hasPermission("mcmmo.bypass.partylimit")) {
            int maxSize = PartyAPI.getMaxPartySize();
            if (maxSize >= 1 && PartyAPI.getOnlineMembers(name).size() >= maxSize) {
                return PartyResult.fail(PartyError.TEAM_FULL);
            }
        }
        PartyAPI.addToParty(player, name, false);
        return PartyResult.ok(viewOf(name));
    }

    @Override
    public PartyResult forceDisband(UUID teamId) {
        return PartyResult.fail(PartyError.NO_PERMISSION);
    }

    @Override
    public boolean capabilityGap(String capability) {
        return GAP_INVITE_READ.equals(capability)
                || GAP_CREATE.equals(capability)
                || GAP_DISBAND.equals(capability);
    }

    @Override
    public void close() {
    }

    private static String nameOfTeamId(UUID teamId) {
        for (com.gmail.nossr50.datatypes.party.Party party : PartyAPI.getParties()) {
            if (party.getName().equalsIgnoreCase(teamId.toString())) {
                return party.getName();
            }
        }
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!PartyAPI.inParty(online)) {
                continue;
            }
            String name = PartyAPI.getPartyName(online);
            if (name != null && teamId.equals(uuidOf(name))) {
                return name;
            }
        }
        return null;
    }

    static UUID uuidOf(String partyName) {
        return UUID.nameUUIDFromBytes(("mcmmo:" + partyName.toLowerCase(java.util.Locale.ROOT))
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static PartyView viewOf(String partyName) {
        List<PartyView.Member> members = new ArrayList<>();
        UUID leaderId = new UUID(0L, 0L);
        String leaderName = PartyAPI.getPartyLeader(partyName);
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!PartyAPI.inParty(online)) {
                continue;
            }
            String name = PartyAPI.getPartyName(online);
            if (name == null || !name.equalsIgnoreCase(partyName)) {
                continue;
            }
            members.add(new PartyView.Member(online.getUniqueId(), online.getName(), 0L));
            if (leaderName != null && leaderName.equalsIgnoreCase(online.getName())) {
                leaderId = online.getUniqueId();
            }
        }
        if (members.isEmpty()) {
            Map<UUID, String> offline = offlineMembersOf(partyName);
            for (Map.Entry<UUID, String> entry : offline.entrySet()) {
                members.add(new PartyView.Member(entry.getKey(), entry.getValue(), 0L));
                if (leaderName != null && leaderName.equalsIgnoreCase(entry.getValue())) {
                    leaderId = entry.getKey();
                }
            }
        }
        if (members.isEmpty()) {
            return PartyView.empty();
        }
        return new PartyView(uuidOf(partyName), partyName, leaderId,
                PartyAPI.getMaxPartySize(), members);
    }

    private static Map<UUID, String> offlineMembersOf(String partyName) {
        Map<UUID, String> result = new LinkedHashMap<>();
        for (com.gmail.nossr50.datatypes.party.Party party : PartyAPI.getParties()) {
            if (!party.getName().equalsIgnoreCase(partyName)) {
                continue;
            }
            for (Map.Entry<UUID, String> entry : party.getMembers().entrySet()) {
                result.put(entry.getKey(), entry.getValue());
            }
        }
        return result;
    }
}
