package emaki.jiuwu.craft.dungeon.team;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.alessiodp.parties.api.Parties;
import com.alessiodp.parties.api.enums.Status;
import com.alessiodp.parties.api.interfaces.PartiesAPI;
import com.alessiodp.parties.api.interfaces.Party;
import com.alessiodp.parties.api.interfaces.PartyPlayer;

import emaki.jiuwu.craft.dungeon.party.PartyError;
import emaki.jiuwu.craft.dungeon.party.PartyResult;
import emaki.jiuwu.craft.dungeon.party.PartyView;

final class PartiesBackend implements TeamBackend {

    static final String ID = "parties";

    private static final String GAP_INVITE_READ = "invite_read";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean available() {
        return api() != null;
    }

    @Override
    public PartyView of(UUID playerId) {
        PartiesAPI api = api();
        if (api == null || playerId == null) {
            return PartyView.empty();
        }
        return viewOf(api.getPartyOfPlayer(playerId));
    }

    @Override
    public PartyView byId(UUID teamId) {
        PartiesAPI api = api();
        if (api == null || teamId == null) {
            return PartyView.empty();
        }
        return viewOf(api.getParty(teamId));
    }

    @Override
    public PartyResult createTeam(UUID leaderId, String baseName) {
        PartiesAPI api = api();
        if (api == null) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        PartyPlayer leader = api.getPartyPlayer(leaderId);
        if (leader == null) {
            return PartyResult.fail(PartyError.TARGET_NOT_FOUND);
        }
        if (api.isPlayerInParty(leaderId)) {
            return PartyResult.fail(PartyError.ALREADY_IN_TEAM);
        }
        if (api.getParty(baseName) != null) {
            return PartyResult.fail(PartyError.NAME_TAKEN);
        }
        return api.createParty(baseName, leader)
                ? PartyResult.ok(viewOf(api.getParty(baseName)))
                : PartyResult.fail(PartyError.INTERNAL_ERROR);
    }

    @Override
    public PartyResult invite(UUID actorId, UUID targetId) {
        PartiesAPI api = api();
        if (api == null) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        Party party = api.getPartyOfPlayer(actorId);
        if (party == null) {
            return PartyResult.fail(PartyError.NOT_IN_TEAM);
        }
        PartyPlayer actor = api.getPartyPlayer(actorId);
        PartyPlayer target = api.getPartyPlayer(targetId);
        if (actor == null || target == null) {
            return PartyResult.fail(PartyError.TARGET_NOT_FOUND);
        }
        if (api.isPlayerInParty(targetId)) {
            return PartyResult.fail(PartyError.TARGET_IN_TEAM);
        }
        if (party.isFull()) {
            return PartyResult.fail(PartyError.TEAM_FULL);
        }
        return party.invitePlayer(actor, target, true) != null
                ? PartyResult.ok(viewOf(party))
                : PartyResult.fail(PartyError.INTERNAL_ERROR);
    }

    @Override
    public PartyResult kick(UUID callerId, UUID targetId) {
        PartiesAPI api = api();
        if (api == null) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        Party party = api.getPartyOfPlayer(callerId);
        if (party == null) {
            return PartyResult.fail(PartyError.NOT_IN_TEAM);
        }
        if (!callerId.equals(party.getLeader())) {
            return PartyResult.fail(PartyError.NOT_LEADER);
        }
        PartyPlayer target = api.getPartyPlayer(targetId);
        if (target == null) {
            return PartyResult.fail(PartyError.TARGET_NOT_FOUND);
        }
        if (!party.getMembers().contains(targetId)) {
            return PartyResult.fail(PartyError.TARGET_NOT_TEAMMATE);
        }
        return party.removeMember(target)
                ? PartyResult.ok(viewOf(party))
                : PartyResult.fail(PartyError.INTERNAL_ERROR);
    }

    @Override
    public PartyResult forceAddMember(UUID teamId, UUID playerId, String playerName) {
        PartiesAPI api = api();
        if (api == null) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        Party party = api.getParty(teamId);
        if (party == null) {
            return PartyResult.fail(PartyError.TEAM_NOT_FOUND);
        }
        PartyPlayer player = api.getPartyPlayer(playerId);
        if (player == null) {
            return PartyResult.fail(PartyError.TARGET_NOT_FOUND);
        }
        if (party.getMembers().contains(playerId)) {
            return PartyResult.ok(viewOf(party));
        }
        if (party.isFull()) {
            return PartyResult.fail(PartyError.TEAM_FULL);
        }
        Status status = api.addPlayerIntoParty(player, party);
        return status == Status.SUCCESS
                ? PartyResult.ok(viewOf(party))
                : PartyResult.fail(mapStatus(status));
    }

    @Override
    public PartyResult forceDisband(UUID teamId) {
        PartiesAPI api = api();
        if (api == null) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        Party party = api.getParty(teamId);
        if (party == null) {
            return PartyResult.fail(PartyError.TEAM_NOT_FOUND);
        }
        Status status = api.deleteParty(party);
        return status == Status.SUCCESS
                ? PartyResult.ok()
                : PartyResult.fail(mapStatus(status));
    }

    @Override
    public boolean capabilityGap(String capability) {
        return GAP_INVITE_READ.equals(capability);
    }

    @Override
    public void close() {
    }

    private static PartiesAPI api() {
        try {
            return Parties.getApi();
        } catch (IllegalStateException exception) {
            return null;
        }
    }

    private static PartyView viewOf(Party party) {
        if (party == null) {
            return PartyView.empty();
        }
        Set<UUID> memberIds = party.getMembers();
        List<PartyView.Member> members = new ArrayList<>(memberIds.size());
        for (UUID memberId : memberIds) {
            Player member = Bukkit.getPlayer(memberId);
            members.add(new PartyView.Member(memberId,
                    member == null ? String.valueOf(memberId) : member.getName(), 0L));
        }
        UUID leader = party.getLeader();
        return new PartyView(party.getId(), party.getName(),
                leader == null ? new UUID(0L, 0L) : leader, 0, members);
    }

    private static PartyError mapStatus(Status status) {
        if (status == null) {
            return PartyError.INTERNAL_ERROR;
        }
        return switch (status) {
            case NOEXIST -> PartyError.TEAM_NOT_FOUND;
            case NOPARTY -> PartyError.NOT_IN_TEAM;
            case ALREADYINPARTY -> PartyError.ALREADY_IN_TEAM;
            case ALREADYEXISTPARTY -> PartyError.NAME_TAKEN;
            case PARTYFULL -> PartyError.TEAM_FULL;
            case SUCCESS -> PartyError.INTERNAL_ERROR;
        };
    }
}
