package emaki.jiuwu.craft.corelib.api.economy;

import java.util.List;

import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.action.ActionResult;

/** Public facade for module economy provider selection and transactions. */
public interface EconomyManager {

    void register(EconomyProvider provider);

    EconomyProvider get(String id);

    List<String> providerIds();

    List<String> availableProviderIds();

    EconomyProvider select(String providerId, String currencyId);

    ActionResult requireSupported(String providerId, String currencyId);

    double getBalance(Player player, String providerId, String currencyId);

    ActionResult add(Player player, String providerId, String currencyId, double amount);

    ActionResult remove(Player player, String providerId, String currencyId, double amount);

    ActionResult set(Player player, String providerId, String currencyId, double amount);
}
