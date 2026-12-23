package emaki.jiuwu.craft.corelib.api.db;

import emaki.jiuwu.craft.corelib.api.db.DbEngine;

import java.util.concurrent.locks.ReentrantLock;

public final class SingleWriterGate {

    private final ReentrantLock lock = new ReentrantLock();
    private final boolean required;

    private SingleWriterGate(boolean required) {
        this.required = required;
    }

    public static SingleWriterGate forEngine(DbEngine engine) {
        return new SingleWriterGate(engine == DbEngine.SQLITE);
    }

    public Scope enter() {
        if (required) {
            lock.lock();
        }
        return new Scope();
    }

    public final class Scope implements AutoCloseable {

        @Override
        public void close() {
            if (required) {
                lock.unlock();
            }
        }
    }
}