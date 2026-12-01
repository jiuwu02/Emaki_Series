package emaki.jiuwu.craft.team.bonus;

import java.util.List;
import java.util.Map;

import emaki.jiuwu.craft.team.config.AppConfig;

public record BonusView(List<AppConfig.AttributeBonus> attributes, double expMultiplier, int expCapPerGain,
        double dropQuantityMultiplier, double dropChanceBonus, int dropMaxStacks, int dropMaxQuantity,
        Map<String, Double> dropMultipliers, boolean applyToMythic, boolean applyToEmakiMobs,
        boolean emakimobsTakeover) {

    private static final BonusView EMPTY = new BonusView(List.of(), 1.0D, 0,
            1.0D, 0.0D, 0, 0, Map.of(), true, true, true);

    public static BonusView empty() {
        return EMPTY;
    }

    public boolean isEmpty() {
        return attributes.isEmpty() && expMultiplier == 1.0D && dropQuantityMultiplier == 1.0D
                && dropChanceBonus == 0.0D;
    }
}
