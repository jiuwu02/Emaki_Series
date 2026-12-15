package emaki.jiuwu.craft.team.integration;

import org.bukkit.plugin.Plugin;

import emaki.jiuwu.craft.attribute.api.EmakiAttributeApi;
import emaki.jiuwu.craft.attribute.api.extension.ContributionProviderRegistration;
import emaki.jiuwu.craft.team.bonus.BonusService;
import emaki.jiuwu.craft.team.bonus.TeamAttributeProvider;

public final class TeamAttributeIntegration implements TeamOptionalAttributeIntegration {

    private final Plugin owner;
    private final BonusService bonuses;
    private ContributionProviderRegistration registration;

    public TeamAttributeIntegration(Plugin owner, BonusService bonuses) {
        this.owner = owner;
        this.bonuses = bonuses;
    }

    @Override
    public void register() {
        if (registration != null || !EmakiAttributeApi.status().usable()) {
            return;
        }
        registration = EmakiAttributeApi.extensions().registerContributionProvider(owner,
                new TeamAttributeProvider(bonuses));
    }

    @Override
    public void close() {
        if (registration != null) {
            registration.close();
            registration = null;
        }
    }
}
