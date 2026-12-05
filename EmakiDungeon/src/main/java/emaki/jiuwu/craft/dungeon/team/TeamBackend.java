package emaki.jiuwu.craft.dungeon.team;

import java.util.UUID;

import emaki.jiuwu.craft.dungeon.party.PartyResult;
import emaki.jiuwu.craft.dungeon.party.PartyView;

public interface TeamBackend {

    String id();

    boolean available();

    PartyView of(UUID playerId);

    PartyView byId(UUID teamId);

    PartyResult createTeam(UUID leaderId, String baseName);

    PartyResult invite(UUID actorId, UUID targetId);

    PartyResult kick(UUID callerId, UUID targetId);

    PartyResult forceAddMember(UUID teamId, UUID playerId, String playerName);

    PartyResult forceDisband(UUID teamId);

    boolean capabilityGap(String capability);

    void close();
}
