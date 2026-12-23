package emaki.jiuwu.craft.dummy.session;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.corelib.api.async.AsyncFailures;
import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.dummy.config.AppConfig;
import emaki.jiuwu.craft.dummy.log.DummyLogger;
import emaki.jiuwu.craft.dummy.log.LogLevel;
import emaki.jiuwu.craft.dummy.transport.DummyTransport;
import emaki.jiuwu.craft.dummy.transport.TransportCallbacks;
import emaki.jiuwu.craft.dummy.transport.TransportEndpoint;
import emaki.jiuwu.craft.dummy.transport.TransportLink;

public final class DummyManager {

    public enum JoinOutcome {
        OK,
        DUPLICATE,
        LIMIT,
        INVALID_NAME,
        FAILED
    }

    public enum LeaveOutcome {
        LEFT,
        NOT_FOUND
    }

    public record JoinResult(JoinOutcome outcome, String detail) {
    }

    public record InteractOutcome(int code, String block) {
    }

    private static final double ARRIVAL_EPSILON = 0.15D;
    private static final double ATTACK_RANGE = 4.0D;
    private static final double PICKUP_RADIUS = 2.0D;
    private static final int MOVE_LOG_EVERY_STEPS = 10;

    private final JavaPlugin plugin;
    private final Supplier<AppConfig> config;
    private final DummyLogger logger;
    private final DummyTransport transport;
    private final EmakiScheduling dispatcher;
    private final Map<String, DummySession> sessions = new ConcurrentHashMap<>();
    private final Set<String> reconcileWarned = ConcurrentHashMap.newKeySet();

    public DummyManager(JavaPlugin plugin, Supplier<AppConfig> config, DummyLogger logger,
            DummyTransport transport, EmakiScheduling dispatcher) {
        this.plugin = plugin;
        this.config = config;
        this.logger = logger;
        this.transport = transport;
        this.dispatcher = dispatcher;
    }

    public Collection<DummySession> all() {
        return new ArrayList<>(sessions.values());
    }

    public DummySession find(String name) {
        if (name == null) {
            return null;
        }
        return sessions.get(name.toLowerCase(Locale.ROOT));
    }

    public int countActive() {
        int count = 0;
        for (DummySession session : sessions.values()) {
            if (session.state() != DummyState.DESTROYED) {
                count++;
            }
        }
        return count;
    }

    public int onlineCount() {
        int count = 0;
        for (DummySession session : sessions.values()) {
            if (session.isOnline()) {
                count++;
            }
        }
        return count;
    }

    public TransportEndpoint endpoint() {
        AppConfig appConfig = config.get();
        if ("velocity".equalsIgnoreCase(appConfig.connectionMode())) {
            return new TransportEndpoint(appConfig.velocityHost(), appConfig.velocityPort());
        }
        return new TransportEndpoint(appConfig.host(), appConfig.port());
    }

    public String nextName() {
        AppConfig appConfig = config.get();
        for (int index = 1; index < 1000; index++) {
            String candidate = appConfig.namePrefix() + index;
            if (find(candidate) == null) {
                return candidate;
            }
        }
        return appConfig.namePrefix() + System.currentTimeMillis();
    }

    public JoinResult join(String name) {
        if (name == null || !name.matches("[A-Za-z0-9_]{3,16}")) {
            return new JoinResult(JoinOutcome.INVALID_NAME, name == null ? "" : name);
        }
        if (find(name) != null) {
            return new JoinResult(JoinOutcome.DUPLICATE, name);
        }
        AppConfig appConfig = config.get();
        if (countActive() >= appConfig.maxDummies()) {
            return new JoinResult(JoinOutcome.LIMIT, String.valueOf(appConfig.maxDummies()));
        }
        DummySession session = new DummySession(name);
        session.gracefulLeave(false);
        session.applyConnectStart();
        sessions.put(name.toLowerCase(Locale.ROOT), session);
        TransportEndpoint endpoint = endpoint();
        if (!openLink(session, endpoint, false)) {
            sessions.remove(name.toLowerCase(Locale.ROOT));
            session.destroy();
            return new JoinResult(JoinOutcome.FAILED, "transport_unavailable");
        }
        return new JoinResult(JoinOutcome.OK, name);
    }

    public LeaveOutcome leave(String name) {
        DummySession session = find(name);
        if (session == null) {
            return LeaveOutcome.NOT_FOUND;
        }
        session.gracefulLeave(true);
        session.destroy();
        TransportLink link = session.link();
        if (link != null && link.isActive()) {
            logger.log(LogLevel.ACTION, session.name(), "leave -> disconnect");
            link.disconnect("left");
        } else {
            logger.log(LogLevel.ACTION, session.name(), "离开 -> 已关闭");
            sessions.remove(session.name().toLowerCase(Locale.ROOT));
        }
        return LeaveOutcome.LEFT;
    }

    public int stopAll() {
        int count = 0;
        for (DummySession session : all()) {
            if (session.state() != DummyState.DESTROYED) {
                leave(session.name());
                count++;
            }
        }
        return count;
    }

    public void closeTransport() {
        transport.shutdown();
    }

    public boolean say(String name, String text) {
        DummySession session = activeSession(name);
        if (session == null) {
            return false;
        }
        session.link().sendChat(text);
        logger.log(LogLevel.ACTION, session.name(), "chat -> " + singleLine(text));
        return true;
    }

    public boolean runCommand(String name, String command) {
        DummySession session = activeSession(name);
        if (session == null) {
            return false;
        }
        session.link().sendCommand(command);
        logger.log(LogLevel.ACTION, session.name(), "command -> " + command);
        return true;
    }

    public boolean startWalk(String name, double x, double y, double z) {
        DummySession session = activeSession(name);
        if (session == null) {
            return false;
        }
        session.walkTarget(x, y, z);
        logger.log(LogLevel.ACTION, session.name(), "walk -> " + formatBlock(x, y, z));
        return true;
    }

    public boolean look(String name, float yaw, float pitch) {
        DummySession session = activeSession(name);
        if (session == null) {
            return false;
        }
        session.link().sendLook(yaw, pitch);
        logger.log(LogLevel.ACTION, session.name(), "look -> yaw=" + yaw + " pitch=" + pitch);
        return true;
    }

    public InteractOutcome interact(String name, Double targetX, Double targetY, Double targetZ) {
        return interact(name, targetX, targetY, targetZ, false);
    }

    public InteractOutcome interact(String name, Double targetX, Double targetY, Double targetZ,
            boolean sneak) {
        DummySession session = activeSession(name);
        if (session == null) {
            return new InteractOutcome(-1, "");
        }
        TransportLink link = session.link();
        if (!link.hasPose()) {
            return new InteractOutcome(-2, "");
        }
        double[] pose = link.pose();
        int blockX;
        int blockY;
        int blockZ;
        if (targetX != null && targetY != null && targetZ != null) {
            blockX = (int) Math.floor(targetX);
            blockY = (int) Math.floor(targetY);
            blockZ = (int) Math.floor(targetZ);
        } else {
            double[] forward = forwardVector((float) pose[3], (float) pose[4]);
            double eyeY = pose[1] + 1.62D;
            blockX = (int) Math.floor(pose[0] + forward[0] * 1.5D);
            blockY = (int) Math.floor(eyeY + forward[1] * 1.5D);
            blockZ = (int) Math.floor(pose[2] + forward[2] * 1.5D);
        }
        int face = dominantFace(pose, blockX, blockY, blockZ);
        if (sneak) {
            holdSneak(session, 2L);
        }
        link.sendInteractBlock(blockX, blockY, blockZ, face);
        String block = formatBlock(blockX, blockY, blockZ);
        logger.log(LogLevel.ACTION, session.name(), "interact -> block="
                + block + " face=" + face);
        return new InteractOutcome(0, block);
    }

    public int attack(String name) {
        DummySession session = activeSession(name);
        if (session == null) {
            return -2;
        }
        Player player = Bukkit.getPlayerExact(session.name());
        if (player == null || !player.isOnline()) {
            int protocolTarget = session.link().sendAttackNearest(ATTACK_RANGE);
            if (protocolTarget >= 0) {
                logger.log(LogLevel.ACTION, session.name(), "attack -> entity=" + protocolTarget);
            }
            return protocolTarget;
        }
        LivingEntity target = nearestAttackTarget(player);
        if (target == null) {
            return -1;
        }
        Location targetLocation = target.getLocation();
        Location eyeLocation = player.getEyeLocation();
        double deltaX = targetLocation.getX() - eyeLocation.getX();
        double deltaY = targetLocation.getY() + target.getHeight() * 0.5D - eyeLocation.getY();
        double deltaZ = targetLocation.getZ() - eyeLocation.getZ();
        float yaw = (float) Math.toDegrees(Math.atan2(-deltaX, deltaZ));
        float pitch = (float) Math.toDegrees(-Math.atan2(deltaY,
                Math.sqrt(deltaX * deltaX + deltaZ * deltaZ)));
        session.link().sendLook(yaw, pitch);
        double damage = attackDamage(player);
        player.swingMainHand();
        target.damage(damage, player);
        logger.log(LogLevel.ACTION, session.name(), "attack -> entity=" + target.getEntityId()
                + " damage=" + String.format(Locale.ROOT, "%.2f", damage));
        return target.getEntityId();
    }

    public int swing(String name, boolean offHand) {
        DummySession session = activeSession(name);
        if (session == null) {
            return -1;
        }
        TransportLink link = session.link();
        if (link == null || !link.hasPose()) {
            return -2;
        }
        if (!link.sendSwing(offHand)) {
            return -2;
        }
        logger.log(LogLevel.ACTION, session.name(), "swing -> " + (offHand ? "off" : "main"));
        return 0;
    }

    public int sneak(String name, String mode) {
        DummySession session = activeSession(name);
        if (session == null) {
            return -1;
        }
        TransportLink link = session.link();
        if (link == null || !link.hasPose()) {
            return -2;
        }
        boolean next;
        String normalized = mode == null ? "" : mode.toLowerCase(Locale.ROOT);
        if ("toggle".equals(normalized)) {
            next = !link.isSneaking();
        } else {
            next = "on".equals(normalized);
        }
        if (!link.sendSneak(next)) {
            return -2;
        }
        logger.log(LogLevel.ACTION, session.name(), "sneak -> " + (next ? "on" : "off"));
        return next ? 1 : 0;
    }

    public int drop(String name, boolean wholeStack) {
        return drop(name, wholeStack, false);
    }

    public int drop(String name, boolean wholeStack, boolean sneak) {
        DummySession session = activeSession(name);
        if (session == null) {
            return -1;
        }
        TransportLink link = session.link();
        if (link == null || !link.hasPose()) {
            return -2;
        }
        if (sneak) {
            holdSneak(session, 2L);
        }
        if (!link.sendDrop(wholeStack)) {
            return -2;
        }
        logger.log(LogLevel.ACTION, session.name(), "drop -> " + (wholeStack ? "all" : "one")
                + (sneak ? " sneak=true" : ""));
        return 0;
    }

    public int hotbar(String name, int slot) {
        DummySession session = activeSession(name);
        if (session == null) {
            return -1;
        }
        if (slot < 1 || slot > 9) {
            return -3;
        }
        TransportLink link = session.link();
        if (link == null || !link.hasPose()) {
            return -2;
        }
        if (!link.sendHeldSlot(slot - 1)) {
            return -2;
        }
        logger.log(LogLevel.ACTION, session.name(), "hotbar -> " + slot);
        return 0;
    }

    public int useItem(String name, boolean offHand) {
        return useItem(name, offHand, 0);
    }

    public int useItem(String name, boolean offHand, int holdTicks) {
        DummySession session = activeSession(name);
        if (session == null) {
            return -1;
        }
        TransportLink link = session.link();
        if (link == null || !link.hasPose()) {
            return -2;
        }
        if (handEmpty(session, offHand)) {
            return -4;
        }
        if (link.sendUseItem(offHand) != 0) {
            return -2;
        }
        int hold = Math.max(0, holdTicks);
        logger.log(LogLevel.ACTION, session.name(), "use -> " + (offHand ? "off" : "main")
                + " hold=" + hold);
        if (hold > 0) {
            schedule(() -> {
                DummySession active = activeSession(name);
                if (active == null) {
                    return;
                }
                TransportLink current = active.link();
                if (current != null && current.isActive()) {
                    current.sendReleaseUse();
                    logger.log(LogLevel.ACTION, active.name(), "release -> after " + hold + "t");
                }
            }, hold);
        }
        return 0;
    }

    public int release(String name) {
        DummySession session = activeSession(name);
        if (session == null) {
            return -1;
        }
        TransportLink link = session.link();
        if (link == null || !link.hasPose()) {
            return -2;
        }
        if (!link.sendReleaseUse()) {
            return -2;
        }
        logger.log(LogLevel.ACTION, session.name(), "release -> main hand");
        return 0;
    }

    public int swap(String name) {
        DummySession session = activeSession(name);
        if (session == null) {
            return -1;
        }
        TransportLink link = session.link();
        if (link == null || !link.hasPose()) {
            return -2;
        }
        if (!link.sendSwapHands()) {
            return -2;
        }
        logger.log(LogLevel.ACTION, session.name(), "swap -> offhand");
        return 0;
    }

    public int leftClickAir(String name) {
        DummySession session = activeSession(name);
        if (session == null) {
            return -1;
        }
        TransportLink link = session.link();
        if (link == null || !link.hasPose()) {
            return -2;
        }
        double[] pose = link.pose();
        float originalYaw = (float) pose[3];
        float originalPitch = (float) pose[4];
        link.sendLook(originalYaw, -90.0F);
        schedule(() -> {
            DummySession active = activeSession(name);
            if (active == null) {
                return;
            }
            TransportLink current = active.link();
            if (current == null || !current.isActive()) {
                return;
            }
            current.sendSwing(false);
            logger.log(LogLevel.ACTION, active.name(), "left-click-air -> swing");
            schedule(() -> {
                DummySession restore = activeSession(name);
                if (restore == null) {
                    return;
                }
                TransportLink restoreLink = restore.link();
                if (restoreLink != null && restoreLink.isActive()) {
                    restoreLink.sendLook(originalYaw, originalPitch);
                }
            }, 2L);
        }, 1L);
        logger.log(LogLevel.ACTION, session.name(), "left-click-air -> queued");
        return 0;
    }

    public int queueCommands(String name, int delayTicks, List<String> commands) {
        DummySession session = activeSession(name);
        if (session == null) {
            return -1;
        }
        List<String> queued = new java.util.ArrayList<>();
        if (commands != null) {
            for (String command : commands) {
                if (command != null && !command.isBlank()) {
                    queued.add(command);
                }
            }
        }
        if (queued.isEmpty()) {
            return -2;
        }
        long step = Math.max(1L, delayTicks);
        for (int index = 0; index < queued.size(); index++) {
            int position = index + 1;
            String command = queued.get(index);
            Runnable action = () -> {
                DummySession active = activeSession(name);
                if (active == null) {
                    return;
                }
                TransportLink current = active.link();
                if (current == null || !current.isActive()) {
                    return;
                }
                current.sendCommand(command);
                logger.log(LogLevel.ACTION, active.name(),
                        "command[" + position + "/" + queued.size() + "] -> " + command);
            };
            if (index == 0) {
                action.run();
            } else {
                schedule(action, step * index);
            }
        }
        return queued.size();
    }

    public int interactEntity(String name) {
        return interactEntity(name, 0, false);
    }

    public int interactEntity(String name, int waitTicks, boolean sneak) {
        DummySession session = activeSession(name);
        if (session == null) {
            return -2;
        }
        TransportLink link = session.link();
        if (link == null || !link.hasPose()) {
            return -2;
        }
        if (sneak) {
            holdSneak(session, Math.max(2L, waitTicks + 2L));
        }
        int entityId = link.sendInteractNearest(ATTACK_RANGE);
        if (entityId >= 0) {
            logger.log(LogLevel.ACTION, session.name(), "interact-entity -> entity=" + entityId);
            return entityId;
        }
        if (waitTicks <= 0) {
            return -1;
        }
        retryInteract(session.name(), waitTicks);
        return -3;
    }

    public int hit(String name) {
        return hit(name, 0, false);
    }

    public int hit(String name, int waitTicks, boolean sneak) {
        DummySession session = activeSession(name);
        if (session == null) {
            return -2;
        }
        TransportLink link = session.link();
        if (link == null || !link.hasPose()) {
            return -2;
        }
        if (sneak) {
            holdSneak(session, Math.max(2L, waitTicks + 2L));
        }
        int entityId = link.sendAttackNearest(ATTACK_RANGE);
        if (entityId >= 0) {
            logger.log(LogLevel.ACTION, session.name(), "hit -> entity=" + entityId);
            return entityId;
        }
        if (waitTicks <= 0) {
            return -1;
        }
        retryHit(session.name(), waitTicks);
        return -3;
    }

    public InteractOutcome dig(String name, Double targetX, Double targetY, Double targetZ) {
        return dig(name, targetX, targetY, targetZ, false);
    }

    public InteractOutcome dig(String name, Double targetX, Double targetY, Double targetZ,
            boolean sneak) {
        DummySession session = activeSession(name);
        if (session == null) {
            return new InteractOutcome(-1, "");
        }
        TransportLink link = session.link();
        if (link == null || !link.hasPose()) {
            return new InteractOutcome(-2, "");
        }
        double[] pose = link.pose();
        int blockX;
        int blockY;
        int blockZ;
        if (targetX != null && targetY != null && targetZ != null) {
            blockX = (int) Math.floor(targetX);
            blockY = (int) Math.floor(targetY);
            blockZ = (int) Math.floor(targetZ);
        } else {
            double[] forward = forwardVector((float) pose[3], (float) pose[4]);
            double eyeY = pose[1] + 1.62D;
            blockX = (int) Math.floor(pose[0] + forward[0] * 1.5D);
            blockY = (int) Math.floor(eyeY + forward[1] * 1.5D);
            blockZ = (int) Math.floor(pose[2] + forward[2] * 1.5D);
        }
        int face = dominantFace(pose, blockX, blockY, blockZ);
        if (sneak) {
            holdSneak(session, 2L);
        }
        if (link.sendDigBlock(blockX, blockY, blockZ, face) != 0) {
            return new InteractOutcome(-2, "");
        }
        String block = formatBlock(blockX, blockY, blockZ);
        logger.log(LogLevel.ACTION, session.name(), "dig -> block=" + block + " face=" + face
                + (sneak ? " sneak=true" : ""));
        return new InteractOutcome(0, block);
    }

    private void retryHit(String name, int remaining) {
        if (remaining <= 0) {
            logger.log(LogLevel.ACTION, name, "hit -> timeout");
            return;
        }
        schedule(() -> {
            DummySession active = activeSession(name);
            if (active == null) {
                return;
            }
            TransportLink link = active.link();
            if (link == null || !link.isActive()) {
                return;
            }
            int entityId = link.sendAttackNearest(ATTACK_RANGE);
            if (entityId >= 0) {
                logger.log(LogLevel.ACTION, active.name(), "hit -> entity=" + entityId);
                return;
            }
            retryHit(name, remaining - 1);
        }, 1L);
    }

    private void retryInteract(String name, int remaining) {
        if (remaining <= 0) {
            logger.log(LogLevel.ACTION, name, "interact-entity -> timeout");
            return;
        }
        schedule(() -> {
            DummySession active = activeSession(name);
            if (active == null) {
                return;
            }
            TransportLink link = active.link();
            if (link == null || !link.isActive()) {
                return;
            }
            int entityId = link.sendInteractNearest(ATTACK_RANGE);
            if (entityId >= 0) {
                logger.log(LogLevel.ACTION, active.name(), "interact-entity -> entity=" + entityId);
                return;
            }
            retryInteract(name, remaining - 1);
        }, 1L);
    }

    private void holdSneak(DummySession session, long ticks) {
        TransportLink link = session.link();
        if (link == null || link.isSneaking() || !link.hasPose()) {
            return;
        }
        if (!link.sendSneak(true)) {
            return;
        }
        schedule(() -> {
            DummySession active = activeSession(session.name());
            if (active == null) {
                return;
            }
            TransportLink current = active.link();
            if (current != null && current.isActive() && current.isSneaking()) {
                current.sendSneak(false);
            }
        }, Math.max(1L, ticks));
    }

    private void schedule(Runnable task, long delayTicks) {
        if (dispatcher == null) {
            logger.log(LogLevel.ERROR, "runtime", "schedule_failed reason=dispatcher_unavailable");
            return;
        }
        try {
            TaskToken token = dispatcher.runGlobalLater(plugin, task, Math.max(1L, delayTicks));
            if (token.cancelled()) {
                logger.log(LogLevel.ERROR, "runtime", "schedule_failed reason=executor_rejected");
            }
        } catch (RuntimeException exception) {
            logger.log(LogLevel.ERROR, "runtime",
                    "schedule_failed reason=" + singleLine(AsyncFailures.describe(exception)));
        }
    }

    private static boolean handEmpty(DummySession session, boolean offHand) {
        Player player = Bukkit.getPlayerExact(session.name());
        if (player == null || !player.isOnline()) {
            return false;
        }
        ItemStack held = offHand ? player.getInventory().getItemInOffHand()
                : player.getInventory().getItemInMainHand();
        return held == null || held.getType().isAir();
    }
    public int click(String name, int slot) {
        DummySession session = activeSession(name);
        if (session == null) {
            return -1;
        }
        int outcome = session.link().clickSlot(slot);
        if (outcome == 0) {
            logger.log(LogLevel.ACTION, session.name(), "click -> slot=" + slot);
            return 0;
        }
        return -2;
    }

    public void tickWalks() {
        AppConfig appConfig = config.get();
        double step = appConfig.movementStep();
        for (DummySession session : sessions.values()) {
            if (!session.walkActive() || session.state() == DummyState.DESTROYED) {
                continue;
            }
            TransportLink link = session.link();
            if (link == null || !link.isActive() || !link.hasPose()) {
                continue;
            }
            double[] pose = link.pose();
            double deltaX = session.walkTargetX() - pose[0];
            double deltaY = session.walkTargetY() - pose[1];
            double deltaZ = session.walkTargetZ() - pose[2];
            double distance = Math.sqrt(deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ);
            if (distance <= ARRIVAL_EPSILON) {
                session.walkFinished();
                logger.log(LogLevel.ACTION, session.name(), "arrive -> "
                        + formatBlock(session.walkTargetX(), session.walkTargetY(), session.walkTargetZ()));
                continue;
            }
            double ratio = Math.min(step, distance) / distance;
            double nextX = pose[0] + deltaX * ratio;
            double nextY = pose[1] + deltaY * ratio;
            double nextZ = pose[2] + deltaZ * ratio;
            float yaw = (float) Math.toDegrees(Math.atan2(-deltaX, deltaZ));
            float pitch = (float) Math.toDegrees(-Math.atan2(deltaY,
                    Math.sqrt(deltaX * deltaX + deltaZ * deltaZ)));
            link.sendMovement(nextX, nextY, nextZ, yaw, (float) pose[4]);
            int counter = session.walkStepCounter() + 1;
            session.walkStepCounter(counter);
            if (counter % MOVE_LOG_EVERY_STEPS == 0) {
                logger.log(LogLevel.ACTION, session.name(), "move -> " + formatBlock(nextX, nextY, nextZ)
                        + " yaw=" + yaw);
            }
        }
    }

    public void tickReconcile() {
        for (DummySession session : sessions.values()) {
            String key = session.name().toLowerCase(Locale.ROOT);
            if (session.joinMismatch() && reconcileWarned.add(key)) {
                logger.log(LogLevel.ERROR, session.name(), "join_reconcile_mismatch protocol_joined="
                        + session.protocolJoined() + " bukkit_joined=" + session.bukkitJoined());
            }
        }
    }

    public void tickPickup() {
        for (DummySession session : sessions.values()) {
            if (session.state() != DummyState.JOINED) {
                continue;
            }
            Player player = Bukkit.getPlayerExact(session.name());
            if (player == null || !player.isOnline()) {
                continue;
            }
            int itemCount = 0;
            int expCount = 0;
            for (Entity entity : player.getNearbyEntities(PICKUP_RADIUS, PICKUP_RADIUS, PICKUP_RADIUS)) {
                if (entity instanceof Item item) {
                    if (item.isDead() || item.getPickupDelay() != 0 || !item.canPlayerPickup()) {
                        continue;
                    }
                    UUID owner = item.getOwner();
                    if (owner != null && !owner.equals(player.getUniqueId())) {
                        continue;
                    }
                    ItemStack stack = item.getItemStack();
                    if (stack.getAmount() <= 0) {
                        continue;
                    }
                    Map<Integer, ItemStack> leftover = player.getInventory().addItem(stack.clone());
                    if (leftover.isEmpty()) {
                        itemCount += stack.getAmount();
                        item.remove();
                    } else {
                        ItemStack rest = leftover.get(0);
                        itemCount += stack.getAmount() - rest.getAmount();
                        item.setItemStack(rest);
                    }
                } else if (entity instanceof ExperienceOrb orb) {
                    if (orb.isDead()) {
                        continue;
                    }
                    int value = orb.getExperience();
                    if (value <= 0) {
                        continue;
                    }
                    expCount += value;
                    orb.remove();
                    player.giveExp(value, true);
                }
            }
            if (itemCount > 0 || expCount > 0) {
                logger.log(LogLevel.EVENT, session.name(),
                        "pickup -> items=" + itemCount + " exp=" + expCount);
            }
        }
    }

    private static LivingEntity nearestAttackTarget(Player player) {
        LivingEntity nearest = null;
        double nearestDistance = ATTACK_RANGE;
        for (Entity entity : player.getNearbyEntities(ATTACK_RANGE, ATTACK_RANGE, ATTACK_RANGE)) {
            if (!(entity instanceof LivingEntity target) || entity instanceof Player
                    || entity instanceof ArmorStand) {
                continue;
            }
            if (target.isDead() || !target.isValid()) {
                continue;
            }
            double distance = player.getLocation().distance(target.getLocation());
            if (distance <= nearestDistance) {
                nearestDistance = distance;
                nearest = target;
            }
        }
        return nearest;
    }

    private static double attackDamage(Player player) {
        AttributeInstance instance = player.getAttribute(Attribute.ATTACK_DAMAGE);
        return instance == null ? 1.0D : instance.getValue();
    }

    public void markBukkitJoin(String name, UUID uniqueId) {
        DummySession session = find(name);
        if (session == null) {
            return;
        }
        if (session.applyBukkitJoin(uniqueId)) {
            logger.log(LogLevel.EVENT, session.name(), "joined bukkit_uuid=" + uniqueId);
        }
    }

    public void markBukkitQuit(String name) {
        DummySession session = find(name);
        if (session == null) {
            return;
        }
        session.applyQuit();
        reconcileWarned.remove(name.toLowerCase(Locale.ROOT));
    }

    public void scheduleReconnect(DummySession session) {
        AppConfig appConfig = config.get();
        if (!appConfig.reconnectEnabled() || session.gracefulLeave()
                || session.state() == DummyState.DESTROYED) {
            return;
        }
        int attempt = session.nextReconnectAttempt();
        int maxAttempts = appConfig.reconnectMaxAttempts();
        if (maxAttempts > 0 && attempt > maxAttempts) {
            logger.log(LogLevel.ERROR, session.name(),
                    "reconnect_gave_up attempts=" + maxAttempts);
            sessions.remove(session.name().toLowerCase(Locale.ROOT));
            session.destroy();
            return;
        }
        int delay = Math.max(1, appConfig.reconnectDelayTicks());
        logger.log(LogLevel.ACTION, session.name(), "reconnect_scheduled attempt=" + attempt
                + " delay=" + delay + "t");
        if (dispatcher == null) {
            logger.log(LogLevel.ERROR, session.name(), "reconnect_unscheduled reason=dispatcher_unavailable");
            return;
        }
        try {
            TaskToken token = dispatcher.runGlobalLater(plugin, () -> reconnect(session), delay);
            if (token.cancelled()) {
                logger.log(LogLevel.ERROR, session.name(), "reconnect_unscheduled reason=executor_rejected");
            }
        } catch (RuntimeException failure) {
            logger.log(LogLevel.ERROR, session.name(), "reconnect_unscheduled reason="
                    + singleLine(AsyncFailures.describe(failure)));
        }
    }

    private void reconnect(DummySession session) {
        if (session.gracefulLeave() || session.state() == DummyState.DESTROYED
                || find(session.name()) != session) {
            return;
        }
        session.applyConnectStart();
        TransportEndpoint endpoint = endpoint();
        if (!openLink(session, endpoint, true)) {
            scheduleReconnect(session);
        }
    }

    private boolean openLink(DummySession session, TransportEndpoint endpoint, boolean reconnect) {
        EmakiScheduling activeDispatcher = dispatcher;
        if (activeDispatcher == null) {
            logger.log(LogLevel.ERROR, session.name(), "connect_unscheduled reason=dispatcher_unavailable"
                    + " endpoint=" + endpoint.host() + ":" + endpoint.port());
            return false;
        }
        int generation = session.nextConnectGeneration();
        TaskToken token;
        try {
            token = activeDispatcher.runAsync(plugin,
                    () -> connectAsync(session, endpoint, generation, reconnect));
        } catch (RuntimeException failure) {
            logger.log(LogLevel.ERROR, session.name(), "connect_unscheduled reason="
                    + singleLine(AsyncFailures.describe(failure)));
            return false;
        }
        if (token == null || token.cancelled()) {
            logger.log(LogLevel.ERROR, session.name(), "connect_unscheduled reason=executor_rejected");
            return false;
        }
        return true;
    }

    private void connectAsync(DummySession session, TransportEndpoint endpoint, int generation,
            boolean reconnect) {
        TransportLink link;
        try {
            link = transport.open(session.name(), endpoint, callbacks(session, generation));
        } catch (RuntimeException failure) {
            applyConnectFailure(session, endpoint, generation, reconnect, failure);
            return;
        }
        boolean applied = runOnOwner(session, () -> {
            if (!acceptGeneration(session, generation)) {
                logger.log(LogLevel.ACTION, session.name(), "connect_discarded endpoint="
                        + endpoint.host() + ":" + endpoint.port());
                closeLinkAsync(session, link);
                return;
            }
            session.link(link);
            logger.log(LogLevel.ACTION, session.name(), (reconnect ? "reconnect" : "join")
                    + " -> connecting endpoint=" + endpoint.host() + ":" + endpoint.port());
        });
        if (!applied) {
            discardLink(session, link);
        }
    }

    private void applyConnectFailure(DummySession session, TransportEndpoint endpoint, int generation,
            boolean reconnect, RuntimeException failure) {
        String reason = singleLine(AsyncFailures.describe(failure));
        runOnOwner(session, () -> {
            if (!acceptGeneration(session, generation)) {
                return;
            }
            logger.log(LogLevel.ERROR, session.name(), (reconnect ? "reconnect_failed" : "connect_failed")
                    + " endpoint=" + endpoint.host() + ":" + endpoint.port() + " reason=" + reason);
            if (reconnect) {
                scheduleReconnect(session);
                return;
            }
            sessions.remove(session.name().toLowerCase(Locale.ROOT));
            session.destroy();
        });
    }

    private boolean acceptGeneration(DummySession session, int generation) {
        return session.isConnectGeneration(generation)
                && !session.gracefulLeave()
                && session.state() != DummyState.DESTROYED
                && find(session.name()) == session;
    }

    private void closeLinkAsync(DummySession session, TransportLink link) {
        EmakiScheduling activeDispatcher = dispatcher;
        if (activeDispatcher != null) {
            try {
                TaskToken token = activeDispatcher.runAsync(plugin, () -> discardLink(session, link));
                if (!token.cancelled()) {
                    return;
                }
            } catch (RuntimeException failure) {
                logger.log(LogLevel.ERROR, session.name(), "connect_release_unscheduled reason="
                        + singleLine(AsyncFailures.describe(failure)));
            }
        }
        discardLink(session, link);
    }

    private void discardLink(DummySession session, TransportLink link) {
        if (link == null) {
            return;
        }
        try {
            link.close();
        } catch (RuntimeException failure) {
            logger.log(LogLevel.ERROR, session.name(), "discard_failed reason="
                    + singleLine(AsyncFailures.describe(failure)));
        }
    }

    private boolean runOnOwner(DummySession session, Runnable task) {
        EmakiScheduling activeDispatcher = dispatcher;
        if (activeDispatcher == null) {
            logger.log(LogLevel.ERROR, session.name(), "connect_apply_skipped reason=dispatcher_unavailable");
            return false;
        }
        try {
            TaskToken token = activeDispatcher.runGlobal(plugin, task);
            return !token.cancelled();
        } catch (RuntimeException failure) {
            logger.log(LogLevel.ERROR, session.name(), "connect_apply_failed reason="
                    + singleLine(AsyncFailures.describe(failure)));
            return false;
        }
    }

    public boolean inventoryCount(String name, int[] outCount) {
        DummySession session = find(name);
        if (session == null) {
            return false;
        }
        outCount[0] = session.inventoryCount();
        return true;
    }

    private DummySession activeSession(String name) {
        DummySession session = find(name);
        if (session == null || session.link() == null || !session.link().isActive()) {
            return null;
        }
        return session;
    }

    private TransportCallbacks callbacks(DummySession session, int generation) {
        return new TransportCallbacks() {
            @Override
            public void onProtocolPacket(String direction, String packetName) {
                logger.log(LogLevel.RECV, session.name(),
                        "protocol " + direction + " packet=" + packetName);
            }

            @Override
            public void onRecvEvent(String kind, String detail) {
                logger.log(LogLevel.RECV, session.name(), kind + " | " + singleLine(detail));
            }

            @Override
            public void onJoined(int entityId) {
                if (!session.isConnectGeneration(generation)) {
                    return;
                }
                boolean reconciled = session.applyProtocolJoin(entityId);
                logger.log(LogLevel.RECV, session.name(), "join_game entity=" + entityId);
                if (reconciled) {
                    logger.log(LogLevel.EVENT, session.name(), "join_reconciled protocol+bukkit");
                }
            }

            @Override
            public void onTeleport(double x, double y, double z, float yaw, float pitch) {
                logger.log(LogLevel.RECV, session.name(), "teleport -> " + formatBlock(x, y, z)
                        + " yaw=" + yaw + " pitch=" + pitch);
            }

            @Override
            public void onServerMessage(String text, boolean overlay) {
                logger.log(LogLevel.RECV, session.name(),
                        (overlay ? "actionbar" : "message") + " | " + singleLine(text));
            }

            @Override
            public void onWindowOpened(int windowId, String title) {
                logger.log(LogLevel.RECV, session.name(),
                        "window_open id=" + windowId + " title=" + singleLine(title));
            }

            @Override
            public void onWindowContent(int windowId, int stateId, int itemCount) {
                if (windowId == 0) {
                    session.inventoryCount(itemCount);
                }
                logger.log(LogLevel.RECV, session.name(),
                        "window=" + windowId + " state=" + stateId + " items=" + itemCount);
            }

            @Override
            public void onWindowClosed(int windowId) {
                logger.log(LogLevel.RECV, session.name(), "window_closed id=" + windowId);
            }

            @Override
            public void onKicked(String reason) {
                logger.log(LogLevel.ERROR, session.name(), "kicked | " + singleLine(reason));
            }

            @Override
            public void onClosed(String reason) {
                boolean graceful = session.gracefulLeave();
                if (!graceful && !session.isConnectGeneration(generation)) {
                    logger.log(LogLevel.ACTION, session.name(), "closed stale | " + singleLine(reason));
                    return;
                }
                session.applyTransportClose();
                if (graceful) {
                    logger.log(LogLevel.ACTION, session.name(), "closed | " + singleLine(reason));
                    sessions.remove(session.name().toLowerCase(Locale.ROOT));
                    session.destroy();
                    return;
                }
                logger.log(LogLevel.ERROR, session.name(), "connection_lost | " + singleLine(reason));
                scheduleReconnect(session);
            }
        };
    }

    private static double[] forwardVector(float yaw, float pitch) {
        double yawRadians = Math.toRadians(yaw);
        double pitchRadians = Math.toRadians(pitch);
        double cosPitch = Math.cos(pitchRadians);
        return new double[] {
                -Math.sin(yawRadians) * cosPitch,
                -Math.sin(pitchRadians),
                Math.cos(yawRadians) * cosPitch
        };
    }

    private static int dominantFace(double[] pose, int blockX, int blockY, int blockZ) {
        double eyeY = pose[1] + 1.62D;
        double deltaX = pose[0] - (blockX + 0.5D);
        double deltaY = eyeY - (blockY + 0.5D);
        double deltaZ = pose[2] - (blockZ + 0.5D);
        double absX = Math.abs(deltaX);
        double absY = Math.abs(deltaY);
        double absZ = Math.abs(deltaZ);
        if (absX >= absY && absX >= absZ) {
            return deltaX > 0 ? 5 : 4;
        }
        if (absY >= absZ) {
            return deltaY > 0 ? 1 : 0;
        }
        return deltaZ > 0 ? 3 : 2;
    }

    private static String formatBlock(double x, double y, double z) {
        return String.format(Locale.ROOT, "%.1f,%.1f,%.1f", x, y, z);
    }

    private static String singleLine(String text) {
        if (text == null) {
            return "";
        }
        String normalized = text.replace('\n', ' ').replace('\r', ' ').trim();
        return normalized.length() > 300 ? normalized.substring(0, 300) : normalized;
    }
}
