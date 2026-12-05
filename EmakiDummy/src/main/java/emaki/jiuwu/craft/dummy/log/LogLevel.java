package emaki.jiuwu.craft.dummy.log;

public enum LogLevel {
    ACTION("ACTION", "action"),
    RECV("RECV", "recv"),
    EVENT("EVENT", "event"),
    SCENARIO("SCENARIO", "scenario"),
    ASSERT("ASSERT", "assert"),
    ERROR("ERROR", "error");

    private final String token;
    private final String tagKey;

    LogLevel(String token, String tagKey) {
        this.token = token;
        this.tagKey = tagKey;
    }

    public String token() {
        return token;
    }

    public String tagKey() {
        return tagKey;
    }
}
