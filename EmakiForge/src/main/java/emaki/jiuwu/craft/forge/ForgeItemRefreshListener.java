package emaki.jiuwu.craft.forge;

import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.item.AbstractPlayerItemRefreshListener;
import emaki.jiuwu.craft.corelib.api.item.PlayerItemRefreshService;

final class ForgeItemRefreshListener extends AbstractPlayerItemRefreshListener {

    private final EmakiForgePlugin plugin;

    ForgeItemRefreshListener(EmakiForgePlugin plugin, EmakiScheduling scheduling) {
        super(plugin, scheduling);
        this.plugin = plugin;
    }

    @Override
    protected PlayerItemRefreshService refreshService() {
        return plugin.itemRefreshService();
    }
}
