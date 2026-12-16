package emaki.jiuwu.craft.dummy.transport;

public interface TransportLink extends AutoCloseable {

    boolean isActive();

    void sendChat(String text);

    void sendCommand(String command);

    void sendMovement(double x, double y, double z, float yaw, float pitch);

    void sendLook(float yaw, float pitch);

    void sendInteractBlock(int x, int y, int z, int face);

    int sendAttackNearest(double maxDistance);

    int clickSlot(int slot);

    boolean sendSwing(boolean offHand);

    boolean sendSneak(boolean shift);

    boolean sendDrop(boolean wholeStack);

    boolean sendHeldSlot(int slot);

    int sendUseItem(boolean offHand);

    boolean sendSwapHands();

    boolean sendReleaseUse();

    int sendInteractNearest(double maxDistance);

    int sendDigBlock(int x, int y, int z, int face);

    boolean isSneaking();

    double[] pose();

    boolean hasPose();

    void disconnect(String reason);

    @Override
    void close();
}
