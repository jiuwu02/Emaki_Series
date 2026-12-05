package emaki.jiuwu.craft.dungeon.team;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.dungeon.party.Party;
import emaki.jiuwu.craft.dungeon.party.PartyError;
import emaki.jiuwu.craft.dungeon.party.PartyResult;
import emaki.jiuwu.craft.dungeon.party.PartyService;
import emaki.jiuwu.craft.dungeon.party.PartyView;

final class BuiltinTeamBackend implements TeamBackend {

    static final String ID = "default";

    private final PartyService service;

    BuiltinTeamBackend(PartyService service) {
        this.service = service;
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean available() {
        return service != null;
    }

    @Override
    public PartyView of(UUID playerId) {
        if (service == null || playerId == null) {
            return PartyView.empty();
        }
        return viewOf(service.partyOf(playerId));
    }

    @Override
    public PartyView byId(UUID teamId) {
        if (service == null || teamId == null) {
            return PartyView.empty();
        }
        return viewOf(service.partyById(teamId));
    }

    @Override
    public PartyResult createTeam(UUID leaderId, String baseName) {
        if (service == null) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        Player leader = Bukkit.getPlayer(leaderId);
        if (leader == null) {
            return PartyResult.fail(PartyError.TARGET_OFFLINE);
        }
        return resultOf(service.create(leader), service.partyOf(leaderId));
    }

    @Override
    public PartyResult invite(UUID actorId, UUID targetId) {
        if (service == null) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        Player actor = Bukkit.getPlayer(actorId);
        if (actor == null) {
            return PartyResult.fail(PartyError.TARGET_OFFLINE);
        }
        return resultOf(service.invite(actor, targetId), null);
    }

    @Override
    public PartyResult kick(UUID callerId, UUID targetId) {
        if (service == null) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        Player caller = Bukkit.getPlayer(callerId);
        if (caller == null) {
            return PartyResult.fail(PartyError.TARGET_OFFLINE);
        }
        return resultOf(service.kick(caller, targetId), null);
    }

    @Override
    public PartyResult forceAddMember(UUID teamId, UUID playerId, String playerName) {
        if (service == null) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        return resultOf(service.forceAddMember(teamId, playerId), service.partyById(teamId));
    }

    @Override
    public PartyResult forceDisband(UUID teamId) {
        if (service == null) {
            return PartyResult.fail(PartyError.INTERNAL_ERROR);
        }
        List<UUID> members = service.forceDisband(teamId);
        return members.isEmpty()
                ? PartyResult.fail(PartyError.TEAM_NOT_FOUND)
                : PartyResult.ok();
    }

    @Override
    public boolean capabilityGap(String capability) {
        return false;
    }

    @Override
    public void close() {
    }

    private PartyView viewOf(Party party) {
        if (party == null) {
            return PartyView.empty();
        }
        List<PartyView.Member> members = new ArrayList<>(party.size());
        for (UUID memberId : party.members()) {
            Player member = Bukkit.getPlayer(memberId);
            members.add(new PartyView.Member(memberId,
                    member == null ? String.valueOf(memberId) : member.getName(), 0L));
        }
        return new PartyView(party.id(), "", party.leaderId(),
                service == null ? 0 : service.maxSize(), members);
    }

    private PartyResult resultOf(PartyService.InviteResult result, Party party) {
        return result == PartyService.InviteResult.OK
                ? PartyResult.ok(viewOf(party))
                : PartyResult.fail(mapInviteError(result));
    }

    private PartyError mapInviteError(PartyService.InviteResult result) {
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
