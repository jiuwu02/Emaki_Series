package emaki.jiuwu.craft.corelib.api.display;

public interface DisplayLifetimeSpec {

    String groupKey();

    String runtimeKey();

    boolean hasLifetime();

    int lifetimeTicks();
}