package emaki.jiuwu.craft.corelib.api.economy;

import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.action.ActionResult;

public interface EconomyProvider {

    String id();

    boolean isAvailable();

    double getBalance(Player player, String currencyId);

    ActionResult add(Player player, String currencyId, double amount);

    ActionResult remove(Player player, String currencyId, double amount);

    ActionResult set(Player player, String currencyId, double amount);
}