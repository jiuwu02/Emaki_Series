package emaki.jiuwu.craft.team.storage;

import emaki.jiuwu.craft.team.registry.TeamRegistry;

public interface TeamStore {

    String backendId();

    void loadInto(TeamRegistry registry);

    boolean saveAll(TeamRegistry registry);
}
