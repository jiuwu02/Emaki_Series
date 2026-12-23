package emaki.jiuwu.craft.corelib.api.progression;

public interface Progression<T> {

    T valueAt(int level);
}