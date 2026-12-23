package emaki.jiuwu.craft.corelib.api.display;

import emaki.jiuwu.craft.corelib.api.display.TextDisplaySpec;

import emaki.jiuwu.craft.corelib.api.display.DisplayKey;

public interface TextDisplayService {

    void upsert(TextDisplaySpec spec);

    void remove(DisplayKey key);

    void removeGroup(String namespace, String group);

    void removeGroupPrefix(String namespace, String groupPrefix);

    void removeNamespace(String namespace);

    void shutdown();

    String backendName();
}