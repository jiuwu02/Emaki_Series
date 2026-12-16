package emaki.jiuwu.craft.dungeon.trigger;

import java.util.Set;

public enum TriggerType {
    onEnter("enter", Set.of("player", "partyId")),
    onChallengeStart("challenge_start", Set.of("difficulty", "dropMode", "windowSeconds")),
    onChallengeCancel("challenge_cancel", Set.of("reason")),
    onReadyAll("ready_all", Set.of("dungeon", "party")),
    onExit("exit", Set.of("player", "reason")),
    onComplete("complete", Set.of("score", "durationMs")),
    onFail("fail", Set.of("reason", "detail")),
    onEnding("ending", Set.of("endingId", "optionCase")),
    onRoomEnter("room_enter", Set.of("player", "roomId")),
    onRoomClear("room_clear", Set.of("roomId")),
    onGateOpen("gate_open", Set.of("gateId", "condition")),
    onCheckpoint("checkpoint", Set.of("player", "checkpointId")),
    onWaveStart("wave_start", Set.of("spawnId", "wave")),
    onWaveClear("wave_clear", Set.of("spawnId", "wave")),
    onBossSpawn("boss_spawn", Set.of("bossId")),
    onBossKill("boss_kill", Set.of("bossId")),
    onKillCount("kill_count", Set.of("player", "count")),
    onMobDeath("mob_death", Set.of("mobId", "source", "mobType", "mobName", "level", "killer", "killerType", "isBoss", "spawnId", "wave", "x", "y", "z", "drops")),
    onDeath("player_death", Set.of("player", "remaining", "cause", "killer", "killerType", "killerMobId", "killerSource", "x", "y", "z", "world", "lastDamage")),
    onRespawn("respawn", Set.of("player")),
    onDisconnect("disconnect", Set.of("player")),
    onReconnect("reconnect", Set.of("player")),
    onOptionTrigger("option_trigger", Set.of("optionId", "selectMode", "selected")),
    onOptionConfirm("option_confirm", Set.of("optionId", "selected")),
    onSealPath("seal_path", Set.of("optionId", "sealed")),
    onTimerMark("timer_mark", Set.of("seconds")),
    onTimeoutWarn("timeout_warn", Set.of("seconds")),
    onRegionEnter("region_enter", Set.of("player", "triggerId")),
    onInteract("interact", Set.of("triggerId", "player")),
    onBlockActivate("block_activate", Set.of("player", "mechanismId")),
    onRedstoneSignal("redstone_signal", Set.of("mechanismId")),
    onChestOpen("chest_open", Set.of("player", "chestId")),
    onBlockInteract("block_interact", Set.of("player", "blockId")),
    onDestroy("destroy", Set.of("instanceId", "outcome")),
    onScoreReady("score_ready", Set.of("score", "durationMs")),
    onSettlePartial("settle_partial", Set.of("steps")),
    onPartyInvite("party_invite", Set.of("party", "target", "player")),
    onPartyJoin("party_join", Set.of("party", "count", "player")),
    onPartyLeave("party_leave", Set.of("party", "player")),
    onInstanceFull("instance_full", Set.of("dungeon")),
    onPlayerJoinServer("player_join_server", Set.of("player")),
    onDailyReset("daily_reset", Set.of("period")),
    onAdminForceStop("admin_force_stop", Set.of("instanceId", "trigger")),
    onCommandDenied("command_denied", Set.of("player", "command", "verdict", "source")),
    onPlayerDamage("player_damage", Set.of("attacker", "victim", "damage", "cause", "isCritical", "isBlocked")),
    onPlayerHeal("player_heal", Set.of("healer", "target", "amount", "cause")),
    onMobDamage("mob_damage", Set.of("attacker", "victimMobId", "damage", "remainingHealth")),
    onMobSpawn("mob_spawn", Set.of("mobId", "source", "spawnId", "wave", "x", "y", "z")),
    onMobDespawn("mob_despawn", Set.of("mobId", "source", "reason")),
    onPlayerRevive("player_revive", Set.of("player", "method")),
    onItemPickup("item_pickup", Set.of("player", "itemId", "amount")),
    onItemDrop("item_drop", Set.of("player", "itemId", "amount")),
    onPlayerChat("player_chat", Set.of("player", "channel", "message")),
    onScoreUpdate("score_update", Set.of("player", "damage", "kills", "heal", "death", "defense", "total")),
    onLowHealth("low_health", Set.of("player", "healthPercent")),
    onTimerTick("timer_tick", Set.of("moduleId", "remainingSeconds")),
    onPotionEffect("potion_effect", Set.of("player", "effectType", "amplifier", "duration")),
    onInteractEntity("interact_entity", Set.of("player", "entityUuid", "entityType", "mobId")),
    onKillStreak("kill_streak", Set.of("player", "moduleId", "count", "mobId"));

    private final String id;
    private final Set<String> contextKeys;

    TriggerType(String id, Set<String> contextKeys) {
        this.id = id;
        this.contextKeys = Set.copyOf(contextKeys);
    }

    public String id() {
        return id;
    }

    public String coreId() {
        return "emakidungeon:" + id;
    }

    public Set<String> contextKeys() {
        return contextKeys;
    }
}
