package emaki.jiuwu.craft.corelib.api.script.host;

import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;

/** API-facing script host facade. */
public interface ScriptHost extends AutoCloseable {

    static boolean isEngineAvailable() {
        return EmakiCoreLibApi.isScriptEngineAvailable();
    }

    ScriptLoadReport load();

    ScriptLoadReport reload();

    ScriptCallbackRunner callbackRunner();

    @Override
    void close();
}
