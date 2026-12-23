package emaki.jiuwu.craft.corelib.api.action.builtin.stage;

import java.util.Map;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.corelib.api.action.pipeline.compile.ValueParsers;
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

public final class TeleportStage extends BaseStage {

    public TeleportStage() {
        super("teleport", "entity", "把目标传送到指定坐标.",
                CoreTargetRequirement.REQUIRED_ENTITY, CoreActionExecutionDomain.CONTEXT_ENTITY,
                CoreStageParameter.optional("world", CoreStageParameterType.STRING, "",
                        "目标世界, 默认使用目标自身所在世界"),
                CoreStageParameter.optional("x", CoreStageParameterType.STRING, "~", "X 坐标, 支持 ~"),
                CoreStageParameter.optional("y", CoreStageParameterType.STRING, "~", "Y 坐标, 支持 ~"),
                CoreStageParameter.optional("z", CoreStageParameterType.STRING, "~", "Z 坐标, 支持 ~"),
                CoreStageParameter.optional("yaw", CoreStageParameterType.DOUBLE, "", "偏航角"),
                CoreStageParameter.optional("pitch", CoreStageParameterType.DOUBLE, "", "俯仰角"));
    }

    @Override
    public @NotNull CoreActionOutcome execute(@NotNull CoreStageContext context,
            @NotNull CoreResolvedArguments arguments) {
        Entity target = StageSupport.entity(context.currentTarget());
        if (target == null) {
            return CoreActionOutcome.skipped("action.stage.common.not_entity");
        }
        Location base = target.getLocation();
        World world = StageSupport.world(arguments.getString("world"), base.getWorld());
        if (world == null) {
            return CoreActionOutcome.failure(CoreActionFailureKind.INVALID_CONFIG,
                    "action.stage.teleport.world_not_found",
                    Map.of("world", arguments.getString("world")));
        }
        Location destination = new Location(world,
                ValueParsers.parseCoordinate(arguments.getString("x", "~"), base.getX()),
                ValueParsers.parseCoordinate(arguments.getString("y", "~"), base.getY()),
                ValueParsers.parseCoordinate(arguments.getString("z", "~"), base.getZ()),
                (float) arguments.getDouble("yaw", base.getYaw()),
                (float) arguments.getDouble("pitch", base.getPitch()));
        if (!target.teleport(destination)) {
            return CoreActionOutcome.failure(CoreActionFailureKind.REJECTED,
                    "action.stage.teleport.rejected");
        }
        return CoreActionOutcome.success(Map.of(
                "world", world.getName(),
                "x", destination.getX(),
                "y", destination.getY(),
                "z", destination.getZ()));
    }
}
