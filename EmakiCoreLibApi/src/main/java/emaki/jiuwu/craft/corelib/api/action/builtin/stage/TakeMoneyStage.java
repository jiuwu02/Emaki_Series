package emaki.jiuwu.craft.corelib.api.action.builtin.stage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.MoneyStage;

import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.action.ActionResult;
import emaki.jiuwu.craft.corelib.api.debug.ActionAuditLogger;
import emaki.jiuwu.craft.corelib.api.debug.ActionAuditLogger.OperationType;
import emaki.jiuwu.craft.corelib.api.economy.EconomyManager;

public final class TakeMoneyStage extends MoneyStage {

    public TakeMoneyStage(EconomyManager economyManager, ActionAuditLogger auditLogger) {
        super("take_money", "从目标余额中扣除金钱.", economyManager,
                auditLogger, OperationType.DECREASE, false);
    }

    @Override
    ActionResult perform(EconomyManager economy,
            Player target,
            String provider,
            String currency,
            double amount) {
        return economy.remove(target, provider, currency, amount);
    }
}
