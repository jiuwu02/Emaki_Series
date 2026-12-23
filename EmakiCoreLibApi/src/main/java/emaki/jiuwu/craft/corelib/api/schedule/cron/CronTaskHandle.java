package emaki.jiuwu.craft.corelib.api.schedule.cron;

public interface CronTaskHandle {

    void cancel();

    boolean isCancelled();
}