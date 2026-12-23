package emaki.jiuwu.craft.corelib.api.assembly;

import java.util.List;

/** Public registry contract for item presentation namespaces. */
public interface NamespaceRegistry {

    void register(EmakiNamespaceDefinition definition);

    void unregister(String namespaceId);

    EmakiNamespaceDefinition get(String namespaceId);

    List<EmakiNamespaceDefinition> ordered();

    List<String> orderNamespaces(Iterable<String> namespaceIds);
}
