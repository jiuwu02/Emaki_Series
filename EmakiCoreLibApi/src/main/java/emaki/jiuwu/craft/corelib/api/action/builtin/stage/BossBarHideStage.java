package emaki.jiuwu.craft.corelib.api.action.builtin.stage;

import emaki.jiuwu.craft.corelib.api.action.builtin.stage.BossBarStore;

import java.util.Map;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.corelib.api.action.builtin.BaseStage;
import emaki.jiuwu.craft.corelib.api.action.builtin.StageSupport;
import emaki.jiuwu.craft.corelib.api.action.CoreActionExecutionDomain;
import emaki.jiuwu.craft.corelib.api.action.CoreActionFailureKind;
import emaki.jiuwu.craft.corelib.api.action.CoreActionOutcome;
import emaki.jiuwu.craft.corelib.api.action.CoreResolvedArguments;
import emaki.jiuwu.craft.corelib.api.action.CoreStageContext;
import emaki.jiuwu.craft.corelib.api.action.CoreStageParameter;
import emaki.jiuwu.craft.corelib.api.action.CoreStageParameterType;
import emaki.jiuwu.craft.corelib.api.action.CoreTargetRequirement;
import emaki.jiuwu.craft.corelib.api.text.Texts;

public final class BossBarHideStage extends BaseStage {

    public BossBarHideStage() {
        super("boss_bar_hide", "feedback", "按 id 隐藏玩家的 boss bar.",
                CoreTargetRequirement.REQUIRED_ENTITY, CoreActionExecutionDomain.CONTEXT_ENTITY,
                CoreStageParameter.required("id", CoreStageParameterType.STRING, "首领栏 ID, 或 all"));
    }

    @Override
    public @NotNull CoreActionOutcome execute(@NotNull CoreStageContext context,
            @NotNull CoreResolvedArguments arguments) {
        Player target = StageSupport.player(context.currentTarget());
        if (target == null) {
            return CoreActionOutcome.skipped("action.stage.common.not_player");
        }
        String id = Texts.trim(arguments.getString("id"));
        if (id.isEmpty()) {
            return CoreActionOutcome.failure(CoreActionFailureKind.INVALID_CONFIG,
                    "action.stage.boss_bar.id_required");
        }
        if ("all".equalsIgnoreCase(id) || "*".equals(id)) {
            int removed = BossBarStore.hideAll(target);
            return removed <= 0
                    ? CoreActionOutcome.skipped("action.stage.boss_bar.none_active")
                    : CoreActionOutcome.success(Map.of("removed", removed));
        }
        return BossBarStore.hide(target, id)
                ? CoreActionOutcome.success(Map.of("id", Texts.normalizeId(id)))
                : CoreActionOutcome.skipped("action.stage.boss_bar.not_found");
    }
}
