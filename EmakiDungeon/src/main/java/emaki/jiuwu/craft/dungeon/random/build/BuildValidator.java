package emaki.jiuwu.craft.dungeon.random.build;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;

import emaki.jiuwu.craft.dungeon.random.build.BuildPipeline.Plan;
import emaki.jiuwu.craft.dungeon.random.build.BuildPipeline.PlannedBlock;
import emaki.jiuwu.craft.dungeon.random.layout.AnchorGeometry;
import emaki.jiuwu.craft.dungeon.random.layout.Transforms;
import emaki.jiuwu.craft.dungeon.random.layout.Placement;
import emaki.jiuwu.craft.dungeon.random.layout.Placement.Layout;
import emaki.jiuwu.craft.dungeon.random.layout.Placement.LinkRecord;
import emaki.jiuwu.craft.dungeon.random.layout.Placement.RoomPlacement;
import emaki.jiuwu.craft.dungeon.random.model.TemplateMeta;
import emaki.jiuwu.craft.dungeon.random.model.TemplateModel;
import emaki.jiuwu.craft.dungeon.random.model.TemplateModel.DoorAnchor;

public final class BuildValidator {

    public record Report(List<String> failures) {

        public boolean passed() {
            return failures.isEmpty();
        }
    }

    private final Map<String, TemplateMeta> metas;

    public BuildValidator() {
        this(Map.of());
    }

    /** @param metas 模板元数据, 用于把走廊端口的门换算成世界坐标; 端口父端缺失时按"链接缺失"报 */
    public BuildValidator(Map<String, TemplateMeta> metas) {
        this.metas = metas == null ? Map.of() : metas;
    }

    public Report validate(World world, Layout layout, Plan plan) {
        List<String> failures = new ArrayList<>();
        checkWalkConnectivity(world, layout, failures);
        checkAnchorDocking(world, layout, failures);
        checkSeals(world, layout, failures);
        checkMaskRestore(world, plan, failures);
        return new Report(List.copyOf(failures));
    }

    private void checkWalkConnectivity(World world, Layout layout, List<String> failures) {
        for (LinkRecord link : layout.links()) {
            Placement.Node to = roomOf(layout, link.childNodeId());
            int[] start = portOrRoomAnchorWorld(layout, link);
            if (to == null || start == null) {
                failures.add("walkability: 链接房间缺失 " + link.edgeIndex());
                continue;
            }
            DoorAnchor toAnchor = to.meta().anchor(link.childAnchorId());
            if (toAnchor == null) {
                failures.add("walkability: 链接锚点缺失 " + link.parentAnchorId() + "->" + link.childAnchorId());
                continue;
            }
            int[] goal = to.anchorWorld(toAnchor);
            if (!reachable(world, start, goal)) {
                failures.add("walkability: 不可步行 " + link.parentNodeId() + "->" + link.childNodeId());
            }
        }
    }

    /**
     * 链接父端的门世界坐标: 父端是房间门时按房间算, 是走廊端口时按走廊模板的平移量算。
     *
     * @return {x, y, z}; 父端既不是房间也不是已登记走廊时返回 null
     */
    private int[] portOrRoomAnchorWorld(Layout layout, LinkRecord link) {
        Placement.Node from = roomOf(layout, link.parentNodeId());
        if (from != null) {
            DoorAnchor fromAnchor = from.meta().anchor(link.parentAnchorId());
            return fromAnchor == null ? null : from.anchorWorld(fromAnchor);
        }
        if (!link.portParent()) {
            return null;
        }
        for (var run : layout.corridors()) {
            if (run.edgeIndex() != link.portParentEdge()) {
                continue;
            }
            TemplateMeta meta = run.templateId() == null ? null : metas.get(run.templateId());
            if (meta == null) {
                return null;
            }
            DoorAnchor anchor = meta.anchor(link.parentAnchorId());
            if (anchor == null) {
                return null;
            }
            int[] placement = CorridorAssembler.placementOf(run, meta);
            if (placement == null) {
                return null;
            }
            int[] local = Transforms.transform(meta, run.variant() == null
                    ? new Transforms.Variant(0, false) : run.variant(), anchor.x(), anchor.y(), anchor.z());
            return new int[] {placement[0] + local[0], placement[1] + local[1], placement[2] + local[2]};
        }
        return null;
    }

    private void checkAnchorDocking(World world, Layout layout, List<String> failures) {
        for (LinkRecord link : layout.links()) {
            Placement.Node to = roomOf(layout, link.childNodeId());
            int[] start = portOrRoomAnchorWorld(layout, link);
            if (to == null || start == null) {
                continue;
            }
            Placement.Node from = roomOf(layout, link.parentNodeId());
            DoorAnchor fromAnchor = link.portParent() ? portAnchorOf(layout, link) : from.meta().anchor(link.parentAnchorId());
            DoorAnchor toAnchor = to.meta().anchor(link.childAnchorId());
            if (fromAnchor == null || toAnchor == null) {
                continue;
            }
            String fromFacing = link.portParent()
                    ? Transforms.transformFacing(portVariantOf(layout, link), fromAnchor.facing())
                    : from.anchorFacing(fromAnchor);
            int[] goal = to.anchorWorld(toAnchor);
            for (int[] cell : portOrRoomOpeningCells(layout, link, fromAnchor)) {
                Block block = world.getBlockAt(cell[0], cell[1], cell[2]);
                if (!block.getType().isAir() && !block.isPassable()) {
                    failures.add("docking: 父锚点开口被阻塞 " + link.parentAnchorId());
                    break;
                }
            }
            for (int[] cell : to.anchorCells(toAnchor)) {
                Block block = world.getBlockAt(cell[0], cell[1], cell[2]);
                if (!block.getType().isAir() && !block.isPassable()) {
                    failures.add("docking: 子锚点开口被阻塞 " + link.childAnchorId());
                    break;
                }
            }
            if ("direct".equals(link.form())) {
                if (Math.abs(start[1] - goal[1]) > (TemplateModel.isVertical(fromFacing) ? 1 : 0)
                        || start[0] + TemplateModel.facingDx(fromFacing) != goal[0]
                        || start[2] + TemplateModel.facingDz(fromFacing) != goal[2]) {
                    failures.add("docking: 直连对未对齐 " + link.parentAnchorId() + "->" + link.childAnchorId());
                }
                if (fromAnchor.width() != toAnchor.width() || fromAnchor.height() != toAnchor.height()) {
                    failures.add("docking: 直连截面不一致 " + link.parentAnchorId() + "->" + link.childAnchorId());
                }
            }
        }
    }

    /** 端口父端对应的走廊模板门; 非端口父端或走廊不存在时返回 null。 */
    private DoorAnchor portAnchorOf(Layout layout, LinkRecord link) {
        for (var run : layout.corridors()) {
            if (run.edgeIndex() != link.portParentEdge()) {
                continue;
            }
            TemplateMeta meta = run.templateId() == null ? null : metas.get(run.templateId());
            return meta == null ? null : meta.anchor(link.parentAnchorId());
        }
        return null;
    }

    private Transforms.Variant portVariantOf(Layout layout, LinkRecord link) {
        for (var run : layout.corridors()) {
            if (run.edgeIndex() == link.portParentEdge() && run.variant() != null) {
                return run.variant();
            }
        }
        return new Transforms.Variant(0, false);
    }

    /** 端口父端的开口格: 按走廊模板平移量把门开口格换算到世界; 非端口父端按房间算。 */
    private List<int[]> portOrRoomOpeningCells(Layout layout, LinkRecord link, DoorAnchor fromAnchor) {
        Placement.Node from = roomOf(layout, link.parentNodeId());
        if (from != null) {
            return from.anchorCells(fromAnchor);
        }
        List<int[]> cells = new ArrayList<>();
        for (var run : layout.corridors()) {
            if (run.edgeIndex() != link.portParentEdge()) {
                continue;
            }
            TemplateMeta meta = run.templateId() == null ? null : metas.get(run.templateId());
            int[] placement = meta == null ? null : CorridorAssembler.placementOf(run, meta);
            if (placement == null) {
                break;
            }
            Transforms.Variant variant = portVariantOf(layout, link);
            for (int[] cell : AnchorGeometry.openingCells(fromAnchor)) {
                int[] local = Transforms.transform(meta, variant, cell[0], cell[1], cell[2]);
                cells.add(new int[] {placement[0] + local[0], placement[1] + local[1], placement[2] + local[2]});
            }
            break;
        }
        return cells;
    }

    private void checkSeals(World world, Layout layout, List<String> failures) {
        for (var unconnected : layout.unconnected()) {
            boolean climbable = "ladder".equals(unconnected.connectionKind())
                    || "elevator".equals(unconnected.connectionKind());
            if (climbable) {
                for (int[] cell : unconnectedCells(unconnected)) {
                    Block block = world.getBlockAt(cell[0], cell[1], cell[2]);
                    if (!block.getType().isAir() && !block.isPassable()
                            && block.getType() != org.bukkit.Material.LADDER
                            && block.getType() != org.bukkit.Material.BUBBLE_COLUMN) {
                        failures.add("seal: 垂直连接不可攀爬 " + unconnected.anchorId());
                    }
                }
                continue;
            }
            checkSealCells(world, unconnected, failures, unconnectedCells(unconnected));
        }
    }

    private List<int[]> unconnectedCells(Placement.UnconnectedAnchor anchor) {
        return AnchorGeometry.openingCells(
                new DoorAnchor(anchor.anchorId(), anchor.worldPos()[0], anchor.worldPos()[1], anchor.worldPos()[2],
                        anchor.facing(), anchor.width(), anchor.height(), anchor.worldPos()[1], 1,
                        anchor.policy(), ""));
    }

    private void checkSealCells(World world, Placement.UnconnectedAnchor unconnected,
            List<String> failures, List<int[]> cells) {
        for (int[] cell : cells) {
            Block block = world.getBlockAt(cell[0], cell[1], cell[2]);
            if (TemplateModel.POLICY_SEAL.equals(unconnected.policy())
                    && (block.getType().isAir() || block.isPassable())
                    || TemplateModel.POLICY_KEEP.equals(unconnected.policy())
                    && !block.getType().isAir() && !block.isPassable()) {
                failures.add("seal: 门格状态错误 " + unconnected.anchorId());
                return;
            }
        }
    }

    private void checkMaskRestore(World world, Plan plan, List<String> failures) {
        for (PlannedBlock block : plan.rooms()) {
            BlockData actual = world.getBlockAt(block.x(), block.y(), block.z()).getBlockData();
            if (!actual.getAsString().equals(block.data().getAsString())) {
                failures.add("mask: 还原不一致 " + block.x() + "," + block.y() + "," + block.z());
                if (failures.size() > 32) {
                    return;
                }
            }
        }
    }

    private boolean reachable(World world, int[] start, int[] goal) {
        if (!standing(world, start[0], start[1], start[2]) || !standing(world, goal[0], goal[1], goal[2])) {
            return false;
        }
        Set<Long> visited = new HashSet<>();
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        long startKey = key(start[0], start[1], start[2]);
        visited.add(startKey);
        queue.add(new int[] {start[0], start[1], start[2]});
        int[][] steps = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!queue.isEmpty()) {
            int[] current = queue.poll();
            if (current[0] == goal[0] && current[1] == goal[1] && current[2] == goal[2]) {
                return true;
            }
            for (int[] step : steps) {
                for (int dy = -1; dy <= 1; dy++) {
                    int x = current[0] + step[0];
                    int y = current[1] + dy;
                    int z = current[2] + step[1];
                    long packed = key(x, y, z);
                    if (visited.contains(packed) || !standing(world, x, y, z)) {
                        continue;
                    }
                    visited.add(packed);
                    queue.add(new int[] {x, y, z});
                }
            }
        }
        return false;
    }

    private boolean standing(World world, int x, int y, int z) {
        Block feet = world.getBlockAt(x, y, z);
        if (!feet.getType().isAir() && !feet.isPassable()) {
            return false;
        }
        Block head = world.getBlockAt(x, y + 1, z);
        if (!head.getType().isAir() && !head.isPassable()) {
            return false;
        }
        Block floor = world.getBlockAt(x, y - 1, z);
        return !floor.getType().isAir() && !floor.isPassable();
    }

    private long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFF) << 42) | ((long) (y & 0x1FFFFF) << 21) | (long) (z & 0x3FFFFF);
    }

    private Placement.Node roomOf(Layout layout, int nodeId) {
        // 走廊也是链接的端点, 因此要在全部节点里找, 不能只查 rooms
        return layout.nodeOf(nodeId);
    }
}
