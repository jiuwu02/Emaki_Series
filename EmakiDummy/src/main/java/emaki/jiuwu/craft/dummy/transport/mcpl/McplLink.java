package emaki.jiuwu.craft.dummy.transport.mcpl;

import java.util.BitSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.cloudburstmc.math.vector.Vector3d;
import org.cloudburstmc.math.vector.Vector3i;
import org.geysermc.mcprotocollib.network.Session;
import org.geysermc.mcprotocollib.network.event.session.DisconnectedEvent;
import org.geysermc.mcprotocollib.network.event.session.SessionAdapter;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.mcprotocollib.protocol.data.game.ClientCommand;
import org.geysermc.mcprotocollib.protocol.data.game.ResourcePackStatus;
import org.geysermc.mcprotocollib.protocol.data.game.entity.object.Direction;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.Hand;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.PlayerAction;
import org.geysermc.mcprotocollib.protocol.data.game.entity.player.PositionElement;
import org.geysermc.mcprotocollib.protocol.data.game.inventory.ClickItemAction;
import org.geysermc.mcprotocollib.protocol.data.game.inventory.ContainerActionType;
import org.geysermc.mcprotocollib.protocol.data.game.item.HashedStack;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.packet.common.clientbound.ClientboundDisconnectPacket;
import org.geysermc.mcprotocollib.protocol.packet.common.clientbound.ClientboundKeepAlivePacket;
import org.geysermc.mcprotocollib.protocol.packet.common.clientbound.ClientboundPingPacket;
import org.geysermc.mcprotocollib.protocol.packet.common.clientbound.ClientboundResourcePackPushPacket;
import org.geysermc.mcprotocollib.protocol.packet.common.serverbound.ServerboundKeepAlivePacket;
import org.geysermc.mcprotocollib.protocol.packet.common.serverbound.ServerboundPongPacket;
import org.geysermc.mcprotocollib.protocol.packet.common.serverbound.ServerboundResourcePackPacket;
import org.geysermc.mcprotocollib.protocol.packet.login.clientbound.ClientboundCustomQueryPacket;
import org.geysermc.mcprotocollib.protocol.packet.login.serverbound.ServerboundCustomQueryAnswerPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundLoginPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundPlayerChatPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundRespawnPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundSystemChatPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundBossEventPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundChangeDifficultyPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundCooldownPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.title.ClientboundSetActionBarTextPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.title.ClientboundSetTitleTextPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.title.ClientboundClearTitlesPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.title.ClientboundSetSubtitleTextPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.title.ClientboundSetTitlesAnimationPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundAddEntityPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundEntityPositionSyncPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundMoveEntityPosPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundMoveEntityPosRotPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundRemoveEntitiesPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundRemoveMobEffectPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundTakeItemEntityPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundTeleportEntityPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundUpdateMobEffectPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.player.ClientboundPlayerPositionPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.player.ClientboundSetHealthPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.player.ClientboundSetHeldSlotPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.inventory.ClientboundContainerClosePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.inventory.ClientboundContainerSetContentPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.inventory.ClientboundOpenScreenPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundGameEventPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundLevelParticlesPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundSetTimePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.level.ClientboundSoundPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundChatPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundChatCommandPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundClientCommandPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.ServerboundPlayerLoadedPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.inventory.ServerboundContainerClickPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundAcceptTeleportationPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.level.ServerboundPlayerInputPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundAttackPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundInteractPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundMovePlayerPosRotPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundPlayerActionPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundSetCarriedItemPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundSwingPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundUseItemPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.serverbound.player.ServerboundUseItemOnPacket;

import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.dummy.transport.TransportCallbacks;
import emaki.jiuwu.craft.dummy.transport.TransportLink;

final class McplLink extends SessionAdapter implements TransportLink {

    private static final String PLAYER_TYPE = "player";
    private static final String PLAYER_TYPE_NAMESPACED = "minecraft:player";
    private static final double MAX_FRAME_DELTA = 0.25D;
    private static final double GROUND_EPSILON = 1.0E-9D;
    private static final Set<String> NON_ATTACKABLE_TYPES = Set.of(
            "item", "experience_orb", "arrow", "spectral_arrow", "trident", "firework_rocket",
            "egg", "snowball", "ender_pearl", "experience_bottle", "potion", "splash_potion",
            "lingering_potion", "armor_stand", "item_frame", "glow_item_frame", "painting",
            "marker", "interaction", "area_effect_cloud", "falling_block", "tnt",
            "text_display", "item_display", "block_display", "lightning_bolt");

    private final Session session;
    private final TransportCallbacks callbacks;
    private final AtomicInteger actionSequence = new AtomicInteger();
    private final Map<Integer, EntitySpot> entities = new ConcurrentHashMap<>();

    private volatile boolean active = true;
    private volatile boolean playState;
    private volatile boolean hasPose;
    private volatile boolean onGround = true;
    private volatile boolean sneaking;
    private volatile int currentWindowId;
    private volatile int windowStateId;
    private volatile double x;
    private volatile double y;
    private volatile double z;
    private volatile double yaw;
    private volatile double pitch;

    McplLink(Session session, TransportCallbacks callbacks) {
        this.session = session;
        this.callbacks = callbacks;
    }

    record EntitySpot(double x, double y, double z, String type, boolean player) {
    }

    private void send(Packet packet) {
        if (!playState) {
            callbacks.onProtocolPacket("send", packet.getClass().getSimpleName());
        }
        session.send(packet);
    }

    @Override
    public void packetReceived(Session currentSession, Packet packet) {
        if (!playState) {
            callbacks.onProtocolPacket("recv", packet.getClass().getSimpleName());
        }
        if (packet instanceof ClientboundLoginPacket loginPacket) {
            playState = true;
            callbacks.onJoined(loginPacket.getEntityId());
            send(ServerboundPlayerLoadedPacket.INSTANCE);
        } else if (packet instanceof ClientboundCustomQueryPacket queryPacket) {
            callbacks.onProtocolPacket("query", queryPacket.getChannel().asString());
            send(new ServerboundCustomQueryAnswerPacket(queryPacket.getMessageId()));
        } else if (packet instanceof ClientboundResourcePackPushPacket packPushPacket) {
            UUID packId = packPushPacket.getId();
            send(new ServerboundResourcePackPacket(packId, ResourcePackStatus.ACCEPTED));
            send(new ServerboundResourcePackPacket(packId, ResourcePackStatus.DOWNLOADED));
            send(new ServerboundResourcePackPacket(packId, ResourcePackStatus.SUCCESSFULLY_LOADED));
        } else if (packet instanceof ClientboundSetHealthPacket healthPacket) {
            callbacks.onProtocolPacket("health", String.valueOf(healthPacket.getHealth()));
            if (healthPacket.getHealth() <= 0.0F) {
                send(new ServerboundClientCommandPacket(ClientCommand.PERFORM_RESPAWN));
                callbacks.onProtocolPacket("respawn", "requested");
            }
        } else if (packet instanceof ClientboundRespawnPacket respawnPacket) {
            callbacks.onProtocolPacket("respawn", "accepted");
            entities.clear();
            sneaking = false;
            send(ServerboundPlayerLoadedPacket.INSTANCE);
        } else if (packet instanceof ClientboundPlayerPositionPacket positionPacket) {
            applyServerPosition(positionPacket);
            send(new ServerboundAcceptTeleportationPacket(positionPacket.getId()));
            sendCurrentPose();
            callbacks.onTeleport(x, y, z, (float) yaw, (float) pitch);
        } else if (packet instanceof ClientboundKeepAlivePacket keepAlivePacket) {
            send(new ServerboundKeepAlivePacket(keepAlivePacket.getPingId()));
        } else if (packet instanceof ClientboundPingPacket pingPacket) {
            send(new ServerboundPongPacket(pingPacket.getId()));
        } else if (packet instanceof ClientboundSystemChatPacket systemChatPacket) {
            callbacks.onServerMessage(MiniMessages.plain(systemChatPacket.getContent()),
                    systemChatPacket.isOverlay());
        } else if (packet instanceof ClientboundSetActionBarTextPacket actionBarPacket) {
            callbacks.onServerMessage(MiniMessages.plain(actionBarPacket.getText()), true);
        } else if (packet instanceof ClientboundSetTitleTextPacket titlePacket) {
            callbacks.onServerMessage(MiniMessages.plain(titlePacket.getText()), false);
        } else if (packet instanceof ClientboundPlayerChatPacket playerChatPacket) {
            String text = playerChatPacket.getUnsignedContent() != null
                    ? MiniMessages.plain(playerChatPacket.getUnsignedContent())
                    : playerChatPacket.getContent();
            callbacks.onServerMessage(text, false);
        } else if (packet instanceof ClientboundDisconnectPacket disconnectPacket) {
            callbacks.onKicked(MiniMessages.plain(disconnectPacket.getReason()));
        } else if (packet instanceof ClientboundContainerClosePacket closePacket) {
            callbacks.onWindowClosed(closePacket.getContainerId());
        } else if (packet instanceof ClientboundOpenScreenPacket openScreenPacket) {
            currentWindowId = openScreenPacket.getContainerId();
            callbacks.onWindowOpened(openScreenPacket.getContainerId(),
                    MiniMessages.plain(openScreenPacket.getTitle()));
        } else if (packet instanceof ClientboundContainerSetContentPacket contentPacket) {
            int windowId = contentPacket.getContainerId();
            if (windowId != 0) {
                currentWindowId = windowId;
            }
            windowStateId = contentPacket.getStateId();
            callbacks.onWindowContent(windowId, contentPacket.getStateId(),
                    countStacks(contentPacket.getItems()));
        } else if (packet instanceof ClientboundAddEntityPacket spawnPacket) {
            String typeName = spawnPacket.getType().name().toLowerCase(Locale.ROOT);
            entities.put(spawnPacket.getEntityId(), new EntitySpot(
                    spawnPacket.getX(), spawnPacket.getY(), spawnPacket.getZ(),
                    typeName, isPlayerType(typeName)));
        } else if (packet instanceof ClientboundRemoveEntitiesPacket removePacket) {
            for (int entityId : removePacket.getEntityIds()) {
                entities.remove(entityId);
            }
        } else if (packet instanceof ClientboundMoveEntityPosPacket posPacket) {
            moveEntity(posPacket.getEntityId(), posPacket.getMoveX(), posPacket.getMoveY(),
                    posPacket.getMoveZ());
        } else if (packet instanceof ClientboundMoveEntityPosRotPacket posRotPacket) {
            moveEntity(posRotPacket.getEntityId(), posRotPacket.getMoveX(), posRotPacket.getMoveY(),
                    posRotPacket.getMoveZ());
        } else if (packet instanceof ClientboundTeleportEntityPacket teleportPacket) {
            syncEntity(teleportPacket.getId(), teleportPacket.getPosition().getX(),
                    teleportPacket.getPosition().getY(), teleportPacket.getPosition().getZ(),
                    teleportPacket.getRelatives());
        } else if (packet instanceof ClientboundEntityPositionSyncPacket syncPacket) {
            syncEntity(syncPacket.getId(), syncPacket.getPosition().getX(),
                    syncPacket.getPosition().getY(), syncPacket.getPosition().getZ(), List.of());
        } else if (packet instanceof ClientboundSoundPacket soundPacket) {
            callbacks.onRecvEvent("sound", soundPacket.getSound()
                    + " @ " + soundPacket.getX() + "," + soundPacket.getY() + "," + soundPacket.getZ()
                    + " vol=" + soundPacket.getVolume() + " pitch=" + soundPacket.getPitch());
        } else if (packet instanceof ClientboundLevelParticlesPacket particlePacket) {
            callbacks.onRecvEvent("particle", particlePacket.getParticle()
                    + " @ " + particlePacket.getX() + "," + particlePacket.getY() + ","
                    + particlePacket.getZ() + " amount=" + particlePacket.getAmount());
        } else if (packet instanceof ClientboundBossEventPacket bossPacket) {
            String bossTitle = bossPacket.getTitle() == null ? "" : MiniMessages.plain(bossPacket.getTitle());
            callbacks.onRecvEvent("bossevent", bossPacket.getAction()
                    + " uuid=" + bossPacket.getUuid()
                    + " title=" + singleLineText(bossTitle)
                    + " health=" + bossPacket.getHealth()
                    + " color=" + bossPacket.getColor());
        } else if (packet instanceof ClientboundSetSubtitleTextPacket subtitlePacket) {
            callbacks.onRecvEvent("subtitle", MiniMessages.plain(subtitlePacket.getText()));
        } else if (packet instanceof ClientboundSetTitlesAnimationPacket animationPacket) {
            callbacks.onRecvEvent("titleanim", "in=" + animationPacket.getFadeIn()
                    + " stay=" + animationPacket.getStay() + " out=" + animationPacket.getFadeOut());
        } else if (packet instanceof ClientboundClearTitlesPacket) {
            callbacks.onRecvEvent("cleartitles", "reset");
        } else if (packet instanceof ClientboundUpdateMobEffectPacket effectPacket) {
            callbacks.onRecvEvent("mobeffect", "entity=" + effectPacket.getEntityId()
                    + " effect=" + effectPacket.getEffect()
                    + " amp=" + effectPacket.getAmplifier()
                    + " dur=" + effectPacket.getDuration());
        } else if (packet instanceof ClientboundRemoveMobEffectPacket removeEffectPacket) {
            callbacks.onRecvEvent("removemobeffect", "entity=" + removeEffectPacket.getEntityId()
                    + " effect=" + removeEffectPacket.getEffect());
        } else if (packet instanceof ClientboundSetTimePacket timePacket) {
            callbacks.onRecvEvent("settime", "gametime=" + timePacket.getGameTime()
                    + " clocks=" + timePacket.getClockUpdates().size());
        } else if (packet instanceof ClientboundTakeItemEntityPacket takeItemPacket) {
            callbacks.onRecvEvent("takeitem", "collected=" + takeItemPacket.getCollectedEntityId()
                    + " collector=" + takeItemPacket.getCollectorEntityId()
                    + " count=" + takeItemPacket.getItemCount());
        } else if (packet instanceof ClientboundChangeDifficultyPacket difficultyPacket) {
            callbacks.onRecvEvent("difficulty", difficultyPacket.getDifficulty()
                    + " locked=" + difficultyPacket.isDifficultyLocked());
        } else if (packet instanceof ClientboundGameEventPacket gameEventPacket) {
            callbacks.onRecvEvent("gameevent", gameEventPacket.getNotification()
                    + "=" + gameEventPacket.getValue());
        } else if (packet instanceof ClientboundSetHeldSlotPacket heldSlotPacket) {
            callbacks.onRecvEvent("heldslot", "slot=" + heldSlotPacket.getSlot());
        } else if (packet instanceof ClientboundCooldownPacket cooldownPacket) {
            callbacks.onRecvEvent("cooldown", "group=" + cooldownPacket.getCooldownGroup()
                    + " ticks=" + cooldownPacket.getCooldownTicks());
        }
    }

    private static String singleLineText(String text) {
        if (text == null) {
            return "";
        }
        String normalized = text.replace('\n', ' ').replace('\r', ' ').trim();
        return normalized.length() > 300 ? normalized.substring(0, 300) : normalized;
    }

    @Override
    public void disconnected(DisconnectedEvent event) {
        active = false;
        String reason = event.getReason() != null
                ? MiniMessages.plain(event.getReason())
                : (event.getCause() != null ? String.valueOf(event.getCause().getMessage()) : "closed");
        callbacks.onClosed(reason);
    }

    @Override
    public boolean isActive() {
        return active && session.isConnected();
    }

    @Override
    public void sendChat(String text) {
        send(new ServerboundChatPacket(text, System.currentTimeMillis(), 0L, null, 0,
                new BitSet(0), 0));
    }

    @Override
    public void sendCommand(String command) {
        String normalized = command.startsWith("/") ? command.substring(1) : command;
        send(new ServerboundChatCommandPacket(normalized));
    }

    @Override
    public void sendMovement(double targetX, double targetY, double targetZ, float targetYaw, float targetPitch) {
        double fromX = x;
        double fromY = y;
        double fromZ = z;
        double deltaX = targetX - fromX;
        double deltaY = targetY - fromY;
        double deltaZ = targetZ - fromZ;
        double distance = Math.sqrt(deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ);
        int frames = (int) Math.ceil(distance / MAX_FRAME_DELTA);
        if (frames < 1) {
            frames = 1;
        }
        yaw = targetYaw;
        pitch = targetPitch;
        hasPose = true;
        onGround = Math.abs(deltaY) <= GROUND_EPSILON;
        for (int frame = 1; frame <= frames; frame++) {
            double ratio = (double) frame / frames;
            x = fromX + deltaX * ratio;
            y = fromY + deltaY * ratio;
            z = fromZ + deltaZ * ratio;
            sendCurrentPose();
        }
    }

    @Override
    public void sendLook(float targetYaw, float targetPitch) {
        yaw = targetYaw;
        pitch = targetPitch;
        hasPose = true;
        sendCurrentPose();
    }

    @Override
    public void sendInteractBlock(int blockX, int blockY, int blockZ, int face) {
        send(new ServerboundUseItemOnPacket(Vector3i.from(blockX, blockY, blockZ),
                toDirection(face), Hand.MAIN_HAND, 0.5F, 0.5F, 0.5F, false, false,
                actionSequence.incrementAndGet()));
    }

    @Override
    public int sendAttackNearest(double maxDistance) {
        if (!hasPose) {
            return -1;
        }
        int nearestId = -1;
        double nearestDistance = maxDistance;
        for (Map.Entry<Integer, EntitySpot> entry : entities.entrySet()) {
            EntitySpot spot = entry.getValue();
            if (!attackable(spot)) {
                continue;
            }
            double distance = Math.sqrt(Math.pow(spot.x() - x, 2)
                    + Math.pow(spot.y() - y, 2)
                    + Math.pow(spot.z() - z, 2));
            if (distance <= nearestDistance) {
                nearestDistance = distance;
                nearestId = entry.getKey();
            }
        }
        if (nearestId < 0) {
            return -1;
        }
        send(new ServerboundAttackPacket(nearestId));
        return nearestId;
    }

    @Override
    public int clickSlot(int slot) {
        if (currentWindowId == 0) {
            return -1;
        }
        send(new ServerboundContainerClickPacket(currentWindowId, windowStateId, slot,
                ContainerActionType.CLICK_ITEM, ClickItemAction.LEFT_CLICK,
                new HashedStack(0, 0, Map.of(), Set.of()), Map.of()));
        return 0;
    }

    @Override
    public boolean sendSwing(boolean offHand) {
        if (!hasPose) {
            return false;
        }
        send(new ServerboundSwingPacket(offHand ? Hand.OFF_HAND : Hand.MAIN_HAND));
        return true;
    }

    @Override
    public boolean sendSneak(boolean shift) {
        if (!hasPose) {
            return false;
        }
        sneaking = shift;
        send(new ServerboundPlayerInputPacket(false, false, false, false, false, shift, false));
        return true;
    }

    @Override
    public boolean sendDrop(boolean wholeStack) {
        if (!hasPose) {
            return false;
        }
        int blockX = (int) Math.floor(x);
        int blockY = (int) Math.floor(y);
        int blockZ = (int) Math.floor(z);
        PlayerAction action = wholeStack ? PlayerAction.DROP_ITEM_STACK : PlayerAction.DROP_ITEM;
        send(new ServerboundPlayerActionPacket(action, Vector3i.from(blockX, blockY, blockZ),
                Direction.UP, actionSequence.incrementAndGet()));
        return true;
    }

    @Override
    public boolean sendHeldSlot(int slot) {
        if (slot < 0 || slot > 8) {
            return false;
        }
        send(new ServerboundSetCarriedItemPacket(slot));
        return true;
    }

    @Override
    public int sendUseItem(boolean offHand) {
        if (!hasPose) {
            return -1;
        }
        send(new ServerboundUseItemPacket(offHand ? Hand.OFF_HAND : Hand.MAIN_HAND,
                actionSequence.incrementAndGet(), (float) yaw, (float) pitch));
        return 0;
    }

    @Override
    public boolean sendSwapHands() {
        if (!hasPose) {
            return false;
        }
        send(new ServerboundPlayerActionPacket(PlayerAction.SWAP_HANDS, blockPosition(),
                Direction.DOWN, actionSequence.incrementAndGet()));
        return true;
    }

    @Override
    public boolean sendReleaseUse() {
        if (!hasPose) {
            return false;
        }
        send(new ServerboundPlayerActionPacket(PlayerAction.RELEASE_USE_ITEM, blockPosition(),
                Direction.DOWN, actionSequence.incrementAndGet()));
        return true;
    }

    private Vector3i blockPosition() {
        return Vector3i.from((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
    }

    @Override
    public int sendInteractNearest(double maxDistance) {
        if (!hasPose) {
            return -1;
        }
        EntitySpot nearest = null;
        int nearestId = -1;
        double nearestDistance = maxDistance;
        for (Map.Entry<Integer, EntitySpot> entry : entities.entrySet()) {
            EntitySpot spot = entry.getValue();
            double distance = Math.sqrt(Math.pow(spot.x() - x, 2)
                    + Math.pow(spot.y() - y, 2)
                    + Math.pow(spot.z() - z, 2));
            if (distance <= nearestDistance) {
                nearestDistance = distance;
                nearestId = entry.getKey();
                nearest = spot;
            }
        }
        if (nearest == null) {
            return -1;
        }
        send(new ServerboundInteractPacket(nearestId, Hand.MAIN_HAND,
                Vector3d.from(nearest.x(), nearest.y() + 0.5D, nearest.z()), sneaking));
        return nearestId;
    }

    @Override
    public int sendDigBlock(int blockX, int blockY, int blockZ, int face) {
        if (!hasPose) {
            return -1;
        }
        Direction direction = toDirection(face);
        Vector3i position = Vector3i.from(blockX, blockY, blockZ);
        send(new ServerboundPlayerActionPacket(PlayerAction.START_DIGGING, position,
                direction, actionSequence.incrementAndGet()));
        send(new ServerboundPlayerActionPacket(PlayerAction.FINISH_DIGGING, position,
                direction, actionSequence.incrementAndGet()));
        return 0;
    }

    @Override
    public boolean isSneaking() {
        return sneaking;
    }
    @Override
    public double[] pose() {
        return new double[] { x, y, z, yaw, pitch };
    }

    @Override
    public boolean hasPose() {
        return hasPose;
    }

    @Override
    public void disconnect(String reason) {
        session.disconnect(reason == null || reason.isBlank() ? "bye" : reason);
    }

    @Override
    public void close() {
        active = false;
        session.disconnect("closed");
    }

    private void applyServerPosition(ClientboundPlayerPositionPacket positionPacket) {
        double nextX = positionPacket.getPosition().getX();
        double nextY = positionPacket.getPosition().getY();
        double nextZ = positionPacket.getPosition().getZ();
        double nextYaw = positionPacket.getYRot();
        double nextPitch = positionPacket.getXRot();
        for (PositionElement element : positionPacket.getRelatives()) {
            switch (element) {
                case X -> nextX += x;
                case Y -> nextY += y;
                case Z -> nextZ += z;
                case Y_ROT -> nextYaw += yaw;
                case X_ROT -> nextPitch += pitch;
                default -> {
                }
            }
        }
        x = nextX;
        y = nextY;
        z = nextZ;
        yaw = nextYaw;
        pitch = nextPitch;
        hasPose = true;
    }

    private void sendCurrentPose() {
        send(new ServerboundMovePlayerPosRotPacket(onGround, false, x, y, z,
                (float) yaw, (float) pitch));
    }

    private void moveEntity(int entityId, double moveX, double moveY, double moveZ) {
        entities.computeIfPresent(entityId, (id, spot) -> new EntitySpot(
                spot.x() + moveX, spot.y() + moveY, spot.z() + moveZ, spot.type(), spot.player()));
    }

    private void syncEntity(int entityId, double nextX, double nextY, double nextZ,
            List<PositionElement> relatives) {
        entities.computeIfPresent(entityId, (id, spot) -> {
            double appliedX = nextX;
            double appliedY = nextY;
            double appliedZ = nextZ;
            for (PositionElement element : relatives) {
                switch (element) {
                    case X -> appliedX += spot.x();
                    case Y -> appliedY += spot.y();
                    case Z -> appliedZ += spot.z();
                    default -> {
                    }
                }
            }
            return new EntitySpot(appliedX, appliedY, appliedZ, spot.type(), spot.player());
        });
    }

    private static boolean attackable(EntitySpot spot) {
        if (spot.player()) {
            return false;
        }
        String type = spot.type();
        return !NON_ATTACKABLE_TYPES.contains(type)
                && !type.endsWith("_boat")
                && !type.endsWith("_minecart");
    }

    private static Direction toDirection(int face) {
        return switch (face) {
            case 0 -> Direction.DOWN;
            case 1 -> Direction.UP;
            case 2 -> Direction.NORTH;
            case 3 -> Direction.SOUTH;
            case 4 -> Direction.WEST;
            default -> Direction.EAST;
        };
    }

    private static boolean isPlayerType(String typeName) {
        return PLAYER_TYPE.equals(typeName) || PLAYER_TYPE_NAMESPACED.equals(typeName);
    }

    private static int countStacks(ItemStack[] items) {
        int count = 0;
        if (items == null) {
            return 0;
        }
        for (ItemStack item : items) {
            if (item != null && item.getAmount() > 0) {
                count++;
            }
        }
        return count;
    }
}
