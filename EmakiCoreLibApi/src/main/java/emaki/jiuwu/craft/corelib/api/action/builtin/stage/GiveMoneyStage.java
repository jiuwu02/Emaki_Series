package emaki.jiuwu.craft.corelib.api.action.builtin.stage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.MoneyStage;

import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.action.ActionResult;
import emaki.jiuwu.craft.corelib.api.debug.ActionAuditLogger;
import emaki.jiuwu.craft.corelib.api.debug.ActionAuditLogger.OperationType;
import emaki.jiuwu.craft.corelib.api.economy.EconomyManager;

public final class GiveMoneyStage extends MoneyStage {

    public GiveMoneyStage(EconomyManager economyManager, ActionAuditLogger auditLogger) {
        super("give_money", "为目标余额增加金钱.", economyManager,
                auditLogger, OperationType.INCREASE, false);
    }

    @Override
    ActionResult perform(EconomyManager economy,
            Player target,
            String provider,
            String currency,
            double amount) {
        return economy.add(target, provider, currency, amount);
    }
}
