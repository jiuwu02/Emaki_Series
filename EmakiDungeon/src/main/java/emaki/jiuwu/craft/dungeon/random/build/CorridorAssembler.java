package emaki.jiuwu.craft.dungeon.random.build;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.block.data.BlockData;

import emaki.jiuwu.craft.dungeon.random.build.BuildPipeline.PlannedBlock;
import emaki.jiuwu.craft.dungeon.random.layout.Placement.CorridorRun;
import emaki.jiuwu.craft.dungeon.random.layout.Transforms;
import emaki.jiuwu.craft.dungeon.random.model.TemplateMeta;
import emaki.jiuwu.craft.dungeon.random.model.TemplateModel;
import emaki.jiuwu.craft.dungeon.random.nbt.StructureNbt;

/**
 * 走廊模板拼装。
 *
 * <p>走廊模板是<b>一个完整的 3D 连接体</b>: 它自己的两扇门决定了两端的位置关系, 因此整块模板
 * 只需要<b>平移一次</b>, 让入口门贴到父门外侧即可。出口门的世界坐标随平移自动带出,
 * 子房间从那里接出去, Y 偏移是纯几何推论 —— 不需要楼层概念, 也不需要沿路径逐段平铺。
 *
 * <p>过去按「一条平直的线 + 模板沿线平铺」实现, 是 2D 思路的遗留: 门偏移恒等于模板内两门的
 * 坐标差, 因此永远小于模板长度, 数学上从不真正需要多块平铺; 而把路径切段再逐段铺,
 * 遇到两门不同高 (例如一扇 y=0 一扇 y=4) 就切不出任何直线段, 模板永远铺不出来。
 *
 * <p>模板要求: structure-type = corridor, 且恰好两个门锚点。
 */
public final class CorridorAssembler {

    private CorridorAssembler() {
    }

    /**
     * 模板是否可用于走廊拼装: 走廊类型且至少两扇门。
     *
     * <p>不再要求"恰好两扇": 走廊的入口与出口由门朝向在运行时选定 (见
     * ConstraintLayoutEngine 的 entryAnchorsOf / exitAnchorsOf), 模板有几扇门、
     * 两扇门是否相对、是否共线都不影响能否拼接 —— 与 room_1 有三扇互不相对的门
     * 却照样能接是同一个道理。
     */
    public static boolean isStraightCorridor(TemplateMeta meta) {
        return meta != null
                && TemplateModel.TYPE_CORRIDOR.equals(meta.structureType())
                && meta.anchors().size() >= 2;
    }

    /**
     * 该段走廊模板的平移量与旋转量。
     *
     * <p>节点烘焙与方块铺设必须用同一份平移量, 否则模块节点会与模板实体错位。
     *
     * @return {originX, originY, originZ, rotations}; 无可用模板时为 null
     */
    public static int[] placementOf(CorridorRun run, TemplateMeta meta) {
        if (!isStraightCorridor(meta) || run.cells().isEmpty()) {
            return null;
        }
        Transforms.Variant variant = variantOf(run);
        int[] origin = originOf(run, meta, variant);
        if (origin == null) {
            return null;
        }
        return new int[] {origin[0], origin[1], origin[2], variant.rotations()};
    }

    /**
     * 该段走廊在世界里实际占据的方块坐标 (按模板真实掩码体素算, 含左右两侧与顶部)。
     *
     * <p>引擎的占位与冲突校验必须用这份坐标, 而不是只用路径中心线: 模板宽度通常大于 1,
     * 只标记中心线会让走廊两侧的体素既不被登记也不被校验, 于是直接盖进相邻房间
     * (实机表现为「走廊侵入 room_1」)。返回值与 {@link #assemble} 用同一份平移量,
     * 保证占位范围与最终铺出的方块完全一致。
     *
     * @return 世界坐标 {x, y, z}; 无可用模板时为空
     */
    public static List<int[]> occupiedCells(CorridorRun run, TemplateMeta meta) {
        List<int[]> out = new ArrayList<>();
        if (!isStraightCorridor(meta) || meta.mask() == null || run.cells().isEmpty()) {
            return out;
        }
        Transforms.Variant variant = variantOf(run);
        int[] origin = originOf(run, meta, variant);
        if (origin == null) {
            return out;
        }
        for (long[] entry : meta.mask().cellsList()) {
            int[] local = Transforms.transform(meta, variant,
                    TemplateModel.unpackX(entry[0]), TemplateModel.unpackY(entry[0]),
                    TemplateModel.unpackZ(entry[0]));
            out.add(new int[] {origin[0] + local[0], origin[1] + local[1], origin[2] + local[2]});
        }
        return out;
    }

    /**
     * 把整块走廊模板平移到位。返回的列表可能为空 (无可用模板或没有方块数据)。
     */
    static List<PlannedBlock> assemble(CorridorRun run, TemplateMeta meta,
            StructureNbt.StructureData data, List<BlockData> palette) {
        List<PlannedBlock> out = new ArrayList<>();
        if (!isStraightCorridor(meta) || data == null || palette.isEmpty() || run.cells().isEmpty()) {
            return out;
        }
        Transforms.Variant variant = variantOf(run);
        int[] origin = originOf(run, meta, variant);
        if (origin == null) {
            return out;
        }
        for (StructureNbt.BlockEntry entryBlock : data.blocks()) {
            if (entryBlock.state() < 0 || entryBlock.state() >= palette.size()) {
                continue;
            }
            int[] local = Transforms.transform(meta, variant,
                    entryBlock.x(), entryBlock.y(), entryBlock.z());
            out.add(new PlannedBlock(origin[0] + local[0], origin[1] + local[1], origin[2] + local[2],
                    palette.get(entryBlock.state())));
        }
        return out;
    }

    /** 该段走廊使用的旋转量; 与引擎 addHorizontal 里选出的变体保持一致。 */
    private static Transforms.Variant variantOf(CorridorRun run) {
        return run.variant() == null ? new Transforms.Variant(0, false) : run.variant();
    }

    /**
     * 模板平移量: 让入口门贴到走廊路径的起点。
     *
     * <p>路径起点就是父门外侧那一格 (可行走面层), 因此原点 = 起点 - 入口门的本地坐标。
     * 出口门的世界坐标 = 原点 + 出口门本地坐标, 自动带出两门之间的高差。
     */
    private static int[] originOf(CorridorRun run, TemplateMeta meta, Transforms.Variant variant) {
        CorridorRun.Entry entry = run.entry();
        if (entry == null) {
            // 带 templateId 的走廊段必须带 entry: 没有入口门就无从确定整块模板平移到哪。
            // 返回 null 而不是抛异常, 让调用方把这段当作"无可用模板"跳过, 而不是整次生成崩掉。
            return null;
        }
        int[] entryLocal = Transforms.transform(meta, variant, entry.x(), entry.y(), entry.z());
        return new int[] {run.cells().get(0).x() - entryLocal[0],
                run.cells().get(0).y() + 1 - entryLocal[1],
                run.cells().get(0).z() - entryLocal[2]};
    }
}
