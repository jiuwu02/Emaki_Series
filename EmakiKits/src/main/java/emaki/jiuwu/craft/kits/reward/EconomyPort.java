package emaki.jiuwu.craft.kits.reward;

import emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi;

import emaki.jiuwu.craft.corelib.api.CoreLibHost;
import emaki.jiuwu.craft.corelib.api.action.ActionResult;
import emaki.jiuwu.craft.corelib.api.economy.EconomyManager;
import emaki.jiuwu.craft.kits.config.AppConfig;
import org.bukkit.entity.Player;

import java.util.logging.Level;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import java.util.Map;

public final class EconomyPort {

    private final CoreLibHost coreLib;

    public EconomyPort(CoreLibHost coreLib) {
        this.coreLib = coreLib;
    }

    public EconomyManager economy() {
        return coreLib.economyManager();
    }

    public boolean available() {
        return economy() != null;
    }

    public double balance(Player player, AppConfig.EconomySettings settings) {
        EconomyManager manager = economy();
        return manager == null ? 0D
                : manager.getBalance(player, settings.provider(), settings.currencyId());
    }

    public boolean debit(Player player, AppConfig.EconomySettings settings, double amount) {
        EconomyManager manager = economy();
        if (manager == null) {
            return false;
        }
        try {
            ActionResult result = manager.remove(player, settings.provider(),
                    settings.currencyId(), amount);
            return result != null && result.success();
        } catch (RuntimeException | LinkageError exception) {
            LogTags.send(EmakiCoreLibApi.ownerPlugin(), null, Level.WARNING, "console.debit_failed", Map.of("player", player.getUniqueId(), "amount", amount, "error", exception), exception);
            return false;
        }
    }

    public void refund(Player player, AppConfig.EconomySettings settings, double amount) {
        EconomyManager manager = economy();
        if (manager == null) {
            return;
        }
        try {
            manager.add(player, settings.provider(), settings.currencyId(), amount);
        } catch (RuntimeException | LinkageError exception) {
            LogTags.send(EmakiCoreLibApi.ownerPlugin(), null, Level.SEVERE, "console.debit_refund_failed", Map.of("player", player.getUniqueId(), "amount", amount, "error", exception), exception);
        }
    }
}
