package emaki.jiuwu.craft.dungeon.party;

public final class PartyResult {

    private static final PartyResult OK = new PartyResult(null, null);

    private final PartyError error;
    private final PartyView party;

    private PartyResult(PartyError error, PartyView party) {
        this.error = error;
        this.party = party;
    }

    public static PartyResult ok() {
        return OK;
    }

    public static PartyResult ok(PartyView party) {
        return new PartyResult(null, party == null ? PartyView.empty() : party);
    }

    public static PartyResult fail(PartyError error) {
        return new PartyResult(error, null);
    }

    public boolean isSuccess() {
        return error == null;
    }

    public PartyError error() {
        return error;
    }

    public PartyView party() {
        return party;
    }
}
