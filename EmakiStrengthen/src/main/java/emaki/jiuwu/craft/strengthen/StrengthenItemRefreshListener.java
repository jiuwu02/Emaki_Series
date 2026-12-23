package emaki.jiuwu.craft.strengthen;

import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.item.AbstractPlayerItemRefreshListener;
import emaki.jiuwu.craft.corelib.api.item.PlayerItemRefreshService;

final class StrengthenItemRefreshListener extends AbstractPlayerItemRefreshListener {

    private final EmakiStrengthenPlugin plugin;

    StrengthenItemRefreshListener(EmakiStrengthenPlugin plugin, EmakiScheduling scheduling) {
        super(plugin, scheduling);
        this.plugin = plugin;
    }

    @Override
    protected PlayerItemRefreshService refreshService() {
        return plugin.refreshService();
    }
}
