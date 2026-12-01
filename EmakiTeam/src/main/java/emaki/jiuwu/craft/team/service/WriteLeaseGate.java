package emaki.jiuwu.craft.team.service;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import emaki.jiuwu.craft.corelib.api.data.PlayerDataLease;
import emaki.jiuwu.craft.corelib.api.data.PlayerDataLeases;

public final class WriteLeaseGate {

    private final PlayerDataLease lease;
    private final Map<UUID, Boolean> writable = new ConcurrentHashMap<>();

    public WriteLeaseGate(PlayerDataLease lease) {
        this.lease = lease;
    }

    public boolean leaseEnabled() {
        return lease != null;
    }

    public void acquire(UUID player, Runnable onDenied) {
        if (lease == null) {
            return;
        }
        PlayerDataLeases.acquireWithRetry(lease, player, 3).whenComplete((ignored, throwable) -> {
            if (throwable == null) {
                writable.put(player, true);
                return;
            }
            writable.put(player, false);
            onDenied.run();
        });
    }

    public void release(UUID player) {
        if (lease == null) {
            return;
        }
        writable.remove(player);
        lease.release(player);
    }

    public boolean canWrite(UUID player) {
        return lease == null || writable.getOrDefault(player, false);
    }
}
