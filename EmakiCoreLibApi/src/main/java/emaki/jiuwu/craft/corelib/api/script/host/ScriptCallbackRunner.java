package emaki.jiuwu.craft.corelib.api.script.host;

/** API-facing callback runner; Graal values are passed as plain objects. */
public interface ScriptCallbackRunner {

    Object run(Object function, Object... arguments) throws ScriptCallbackException;
}
