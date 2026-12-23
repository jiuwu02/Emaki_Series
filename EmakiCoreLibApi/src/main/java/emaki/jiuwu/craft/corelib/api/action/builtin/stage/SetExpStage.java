package emaki.jiuwu.craft.corelib.api.action.builtin.stage;
import emaki.jiuwu.craft.corelib.api.action.builtin.stage.ExperienceStage;

import org.bukkit.entity.Player;

import emaki.jiuwu.craft.corelib.api.action.CoreActionOutcome;
import emaki.jiuwu.craft.corelib.api.debug.ActionAuditLogger;
import emaki.jiuwu.craft.corelib.api.debug.ActionAuditLogger.OperationType;

public final class SetExpStage extends ExperienceStage {

    public SetExpStage(ActionAuditLogger auditLogger) {
        super("set_exp", "把目标经验设置为绝对值.", auditLogger, OperationType.SET);
    }

    @Override
    CoreActionOutcome apply(Player target, int amount, boolean levels) {
        if (levels) {
            target.setLevel(amount);
        } else {
            setTotalExperience(target, amount);
        }
        return CoreActionOutcome.success();
    }
}
