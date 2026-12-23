package emaki.jiuwu.craft.corelib.api.execution;

public interface TaskHandle {

    void cancel();

    boolean isCancelled();
}