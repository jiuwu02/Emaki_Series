package emaki.jiuwu.craft.team.bonus;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.attribute.api.extension.AttributeContribution;
import emaki.jiuwu.craft.attribute.api.extension.AttributeContributionProvider;
import emaki.jiuwu.craft.team.config.AppConfig;

public final class TeamAttributeProvider implements AttributeContributionProvider {

    public static final String PROVIDER_ID = "emakiteam";

    private final BonusService bonuses;

    public TeamAttributeProvider(BonusService bonuses) {
        this.bonuses = bonuses;
    }

    @Override
    public @NotNull String id() {
        return PROVIDER_ID;
    }

    @Override
    public int priority() {
        return 50;
    }

    @Override
    public @NotNull Collection<AttributeContribution> collect(@NotNull LivingEntity entity) {
        if (!(entity instanceof Player player)) {
            return List.of();
        }
        BonusView view = bonuses.bonusFor(player.getUniqueId());
        if (view.isEmpty()) {
            return List.of();
        }
        List<AttributeContribution> contributions = new ArrayList<>(view.attributes().size());
        for (AppConfig.AttributeBonus attribute : view.attributes()) {
            contributions.add(new AttributeContribution(attribute.attribute(), attribute.value(),
                    PROVIDER_ID + ":team"));
        }
        return contributions;
    }
}
