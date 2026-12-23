package emaki.jiuwu.craft.corelib.api.action.select;

import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import emaki.jiuwu.craft.corelib.api.action.CoreTargetIdentity;

public record TargetFacts(
        boolean present,
        boolean living,
        boolean player,
        boolean dead,
        String entityType,
        String worldName,
        String plainName,
        double health,
        double maxHealth,
        double distance,
        int experienceLevel,
        int foodLevel,
        String gameMode,
        Set<String> scoreboardTags,
        Map<String, Integer> potionEffects,
        Map<String, Boolean> states,
        Set<String> identitySystems,
        Map<String, CoreTargetIdentity> identities,
        Function<String, Boolean> permissions,
        long worldTime,
        Map<String, Boolean> flags,
        int chunkX,
        int chunkZ,
        String worldWeather,
        Map<Integer, Boolean> slotEmpties) {

    public TargetFacts {
        entityType = entityType == null ? "" : entityType;
        worldName = worldName == null ? "" : worldName;
        plainName = plainName == null ? "" : plainName;
        gameMode = gameMode == null ? "" : gameMode;
        scoreboardTags = scoreboardTags == null ? Set.of() : Set.copyOf(scoreboardTags);
        potionEffects = potionEffects == null ? Map.of() : Map.copyOf(potionEffects);
        states = states == null ? Map.of() : Map.copyOf(states);
        identitySystems = identitySystems == null ? Set.of() : Set.copyOf(identitySystems);
        identities = identities == null ? Map.of() : Map.copyOf(identities);
        permissions = permissions == null ? node -> null : permissions;
        flags = flags == null ? Map.of() : Map.copyOf(flags);
        worldWeather = worldWeather == null ? "" : worldWeather;
        slotEmpties = slotEmpties == null ? Map.of() : Map.copyOf(slotEmpties);
    }

    public record Spec(
            boolean present,
            boolean living,
            boolean player,
            boolean dead,
            String entityType,
            String worldName,
            String plainName,
            double health,
            double maxHealth,
            double distance,
            int experienceLevel,
            int foodLevel,
            String gameMode,
            Set<String> scoreboardTags,
            Map<String, Integer> potionEffects,
            Map<String, Boolean> states,
            Set<String> identitySystems,
            Map<String, CoreTargetIdentity> identities,
            Function<String, Boolean> permissions,
            long worldTime,
            Map<String, Boolean> flags,
            int chunkX,
            int chunkZ,
            String worldWeather,
            Map<Integer, Boolean> slotEmpties) {
    }

    public TargetFacts(Spec spec) {
        this(spec.present(), spec.living(), spec.player(), spec.dead(), spec.entityType(),
                spec.worldName(), spec.plainName(), spec.health(), spec.maxHealth(), spec.distance(),
                spec.experienceLevel(), spec.foodLevel(), spec.gameMode(), spec.scoreboardTags(),
                spec.potionEffects(), spec.states(), spec.identitySystems(), spec.identities(),
                spec.permissions(), spec.worldTime(), spec.flags(), spec.chunkX(), spec.chunkZ(),
                spec.worldWeather(), spec.slotEmpties());
    }

    public TargetFacts(boolean present,
            boolean living,
            boolean player,
            boolean dead,
            String entityType,
            String worldName,
            String plainName,
            double health,
            double maxHealth,
            double distance,
            int experienceLevel,
            int foodLevel,
            String gameMode,
            Set<String> scoreboardTags,
            Map<String, Integer> potionEffects,
            Map<String, Boolean> states,
            Set<String> identitySystems,
            Map<String, CoreTargetIdentity> identities,
            Function<String, Boolean> permissions,
            long worldTime,
            Map<String, Boolean> flags) {
        this(new Spec(present, living, player, dead, entityType, worldName, plainName, health, maxHealth,
                distance, experienceLevel, foodLevel, gameMode, scoreboardTags, potionEffects,
                states, identitySystems, identities, permissions, worldTime, flags,
                Integer.MIN_VALUE, Integer.MIN_VALUE, "", Map.of()));
    }

    public static TargetFacts absent() {
        return new TargetFacts(new Spec(false, false, false, true, "", "", "",
                0D, 0D, -1D, 0, 0, "", Set.of(), Map.of(), Map.of(), Set.of(), Map.of(),
                node -> null, 0L, Map.of(), Integer.MIN_VALUE, Integer.MIN_VALUE, "", Map.of()));
    }

    public Boolean flag(String key) {
        return key == null ? null : flags.get(key);
    }

    public Boolean slotEmpty(int slot) {
        return slotEmpties.get(slot);
    }

    public double healthPercent() {
        return maxHealth <= 0D ? 0D : health / maxHealth * 100D;
    }

    public boolean entityPresent() {
        return present && living;
    }

    public Integer potionAmplifier(String effectKey) {
        return effectKey == null ? null : potionEffects.get(effectKey);
    }

    public Boolean state(String key) {
        return key == null ? null : states.get(key);
    }

    public CoreTargetIdentity identity(String systemId) {
        return systemId == null ? null : identities.get(systemId);
    }

    public boolean identitySystemKnown(String systemId) {
        return systemId != null && identitySystems.contains(systemId);
    }
}