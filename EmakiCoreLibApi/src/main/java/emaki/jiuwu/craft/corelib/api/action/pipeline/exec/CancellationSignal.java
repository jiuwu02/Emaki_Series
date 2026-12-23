package emaki.jiuwu.craft.corelib.api.action.pipeline.exec;

import java.util.concurrent.atomic.AtomicBoolean;

import emaki.jiuwu.craft.corelib.api.action.CoreCancellationToken;

public final class CancellationSignal implements CoreCancellationToken {

    private final AtomicBoolean cancelled = new AtomicBoolean();

    @Override
    public boolean cancelled() {
        return cancelled.get();
    }

    public boolean cancel() {
        return cancelled.compareAndSet(false, true);
    }
}