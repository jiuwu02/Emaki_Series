package emaki.jiuwu.craft.corelib.api.action.builtin.stage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.ExperienceStage;

import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.action.CoreActionOutcome;
import emaki.jiuwu.craft.corelib.api.debug.ActionAuditLogger;
import emaki.jiuwu.craft.corelib.api.debug.ActionAuditLogger.OperationType;

public final class GiveExpStage extends ExperienceStage {

    public GiveExpStage(ActionAuditLogger auditLogger) {
        super("give_exp", "为目标增加经验.", auditLogger, OperationType.INCREASE);
    }

    @Override
    CoreActionOutcome apply(Player target, int amount, boolean levels) {
        if (levels) {
            target.giveExpLevels(amount);
        } else {
            target.giveExp(amount);
        }
        return CoreActionOutcome.success();
    }
}
