package emaki.jiuwu.craft.dungeon.party;

import java.util.List;
import java.util.UUID;

public record PartyView(UUID id, String name, UUID leaderId, int maxMembers, List<Member> members) {

    private static final PartyView EMPTY =
            new PartyView(new UUID(0L, 0L), "", new UUID(0L, 0L), 0, List.of());

    public PartyView {
        members = List.copyOf(members);
    }

    public static PartyView empty() {
        return EMPTY;
    }

    public UUID teamId() {
        return id;
    }

    public boolean isEmpty() {
        return members.isEmpty();
    }

    public int size() {
        return members.size();
    }

    public record Member(UUID playerId, String name, long joinedAt) {
    }
}
