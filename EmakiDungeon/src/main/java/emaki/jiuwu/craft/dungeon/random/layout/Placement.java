package emaki.jiuwu.craft.dungeon.random.layout;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import emaki.jiuwu.craft.dungeon.random.model.TemplateMeta;
import emaki.jiuwu.craft.dungeon.random.model.TemplateModel.DoorAnchor;

public final class Placement {

    /**
     * 可展开节点的公共视图: 房间与走廊都实现它, 让"每个门都是一个分支"成为可能。
     *
     * <p>引擎的 choosePort / expansions / apply / undo 只依赖这个接口, 因此走廊与房间
     * 走完全相同的门展开规则; 两者的差异只在 validNode 里按 isRoom() 分支处理。
     */
    public interface Node {
        int nodeId();

        String typeId();

        TemplateMeta meta();

        Transforms.Variant variant();

        int originX();

        int originY();

        int originZ();

        boolean isRoom();

        default int[] anchorWorld(DoorAnchor anchor) {
            int[] local = Transforms.transform(meta(), variant(), anchor.x(), anchor.y(), anchor.z());
            return new int[] {originX() + local[0], originY() + local[1], originZ() + local[2]};
        }

        default String anchorFacing(DoorAnchor anchor) {
            return Transforms.transformFacing(variant(), anchor.facing());
        }

        default List<int[]> anchorCells(DoorAnchor anchor) {
            List<int[]> result = new ArrayList<>();
            for (int[] cell : AnchorGeometry.openingCells(anchor)) {
                int[] local = Transforms.transform(meta(), variant(), cell[0], cell[1], cell[2]);
                result.add(new int[] {originX() + local[0], originY() + local[1], originZ() + local[2]});
            }
            return result;
        }

        /** 掩码体素的世界坐标; 无掩码时为空。 */
        default List<int[]> maskCells() {
            List<int[]> out = new ArrayList<>();
            if (meta().mask() == null) {
                return out;
            }
            for (long[] entry : meta().mask().cellsList()) {
                int[] local = Transforms.transform(meta(), variant(),
                        emaki.jiuwu.craft.dungeon.random.model.TemplateModel.unpackX(entry[0]),
                        emaki.jiuwu.craft.dungeon.random.model.TemplateModel.unpackY(entry[0]),
                        emaki.jiuwu.craft.dungeon.random.model.TemplateModel.unpackZ(entry[0]));
                out.add(new int[] {originX() + local[0], originY() + local[1], originZ() + local[2]});
            }
            return out;
        }
    }

    public record RoomPlacement(int nodeId, String typeId, TemplateMeta meta,
            Transforms.Variant variant, int originX, int originY, int originZ) implements Node {

        @Override
        public boolean isRoom() {
            return true;
        }

        public boolean overlapsReal(RoomPlacement other) {
            if (meta.mask() == null || other.meta.mask() == null) {
                return false;
            }
            for (long[] entry : meta.mask().cellsList()) {
                int[] world = Transforms.transform(meta, variant,
                        emaki.jiuwu.craft.dungeon.random.model.TemplateModel.unpackX(entry[0]),
                        emaki.jiuwu.craft.dungeon.random.model.TemplateModel.unpackY(entry[0]),
                        emaki.jiuwu.craft.dungeon.random.model.TemplateModel.unpackZ(entry[0]));
                int[] local = Transforms.transformInverse(other.meta(), other.variant(),
                        originX + world[0] - other.originX,
                        originY + world[1] - other.originY,
                        originZ + world[2] - other.originZ);
                if (other.meta.mask().has(local[0], local[1], local[2])) {
                    return true;
                }
            }
            return false;
        }

        public int[] anchorWorld(DoorAnchor anchor) {
            int[] local = Transforms.transform(meta, variant, anchor.x(), anchor.y(), anchor.z());
            return new int[] {originX + local[0], originY + local[1], originZ + local[2]};
        }

        public String anchorFacing(DoorAnchor anchor) {
            return Transforms.transformFacing(variant, anchor.facing());
        }

        public List<int[]> anchorCells(DoorAnchor anchor) {
            List<int[]> result = new ArrayList<>();
            for (int[] cell : AnchorGeometry.openingCells(anchor)) {
                int[] local = Transforms.transform(meta, variant, cell[0], cell[1], cell[2]);
                result.add(new int[] {originX + local[0], originY + local[1], originZ + local[2]});
            }
            return result;
        }

        public boolean boxIntersects(RoomPlacement other) {
            return intersectsBox(other);
        }

        private boolean intersectsBox(RoomPlacement other) {
            int thisMaxX = originX + Transforms.footprintX(meta, variant) - 1;
            int thisMaxZ = originZ + Transforms.footprintZ(meta, variant) - 1;
            int otherMaxX = other.originX + Transforms.footprintX(other.meta, other.variant) - 1;
            int otherMaxZ = other.originZ + Transforms.footprintZ(other.meta, other.variant) - 1;
            return originX <= otherMaxX && thisMaxX >= other.originX
                    && originY + meta.sizeY() - 1 >= other.originY && originY <= other.originY + other.meta.sizeY() - 1
                    && originZ <= otherMaxZ && thisMaxZ >= other.originZ;
        }

        public boolean sharesBoundary(RoomPlacement other) {
            int thisMaxX = originX + Transforms.footprintX(meta, variant) - 1;
            int thisMaxZ = originZ + Transforms.footprintZ(meta, variant) - 1;
            int otherMaxX = other.originX + Transforms.footprintX(other.meta, other.variant) - 1;
            int otherMaxZ = other.originZ + Transforms.footprintZ(other.meta, other.variant) - 1;
            boolean xTouch = thisMaxX + 1 == other.originX || otherMaxX + 1 == originX;
            boolean zTouch = thisMaxZ + 1 == other.originZ || otherMaxZ + 1 == originZ;
            boolean yOverlap = originY + meta.sizeY() - 1 >= other.originY
                    && originY <= other.originY + other.meta.sizeY() - 1;
            boolean xOverlap = originX <= otherMaxX && thisMaxX >= other.originX;
            boolean zOverlap = originZ <= otherMaxZ && thisMaxZ >= other.originZ;
            boolean yTouch = originY + meta.sizeY() == other.originY
                || other.originY + other.meta.sizeY() == originY;
        return (xTouch && yOverlap && zOverlap) || (zTouch && yOverlap && xOverlap)
                || (yTouch && xOverlap && zOverlap);
        }
    }

    /**
     * 走廊节点。
     *
     * <p>走廊与房间同构: 都是一个有原点、有朝向、有若干门的可展开结构。走廊成为节点后,
     * 它剩下的门才能被 choosePort 选中继续延伸 —— 十字走廊因此可以四个方向都接出房间。
     *
     * <p>与房间的唯一差别在 validNode: 走廊必须紧贴房间门, 因此不受 horizontalMargin
     * 的间距约束。
     */
    public record CorridorPlacement(int nodeId, String typeId, TemplateMeta meta,
            Transforms.Variant variant, int originX, int originY, int originZ) implements Node {

        @Override
        public boolean isRoom() {
            return false;
        }
    }

    public record CorridorCell(int x, int y, int z, boolean floorCell) {
    }

    /**
     * 一段走廊。
     *
     * @param sectionWidth  通道净宽, 取自所用门锚点
     * @param sectionHeight 通道净高, 取自所用门锚点; 不再由全局配置固定
     * @param templateId    该段按哪个走廊模板平铺, null 表示纯程序化地板;
     *                      该模板的模块节点与方块使用同一份模板, 保证位置一致
     */
    public record CorridorRun(int edgeIndex, List<CorridorCell> cells, int sectionWidth, int sectionHeight,
            String templateId, Transforms.Variant variant, Entry entry) {

        public CorridorRun(int edgeIndex, List<CorridorCell> cells, int sectionWidth, int sectionHeight) {
            this(edgeIndex, cells, sectionWidth, sectionHeight, null, null, null);
        }

        public CorridorRun(int edgeIndex, List<CorridorCell> cells, int sectionWidth, int sectionHeight,
                String templateId) {
            this(edgeIndex, cells, sectionWidth, sectionHeight, templateId, null, null);
        }

        /**
         * 走廊模板的本地入口门 (未变换的模板坐标) 与所用变体。
         *
         * <p>拼装时用它把整块模板平移到位: 原点 = 路径起点 - 变换后的入口门坐标。
         * 出口门世界坐标随平移自动带出, 两门的高差不需要任何额外声明。
         *
         * @param x 本地 x
         * @param y 本地 y
         * @param z 本地 z
         */
        public record Entry(int x, int y, int z) {
        }
    }

    public record LinkRecord(int edgeIndex, int parentNodeId, int childNodeId,
            String parentAnchorId, String childAnchorId, String form, int heightDiff) {
    }

    public record UnconnectedAnchor(int nodeId, String typeId, String anchorId, String policy,
            int[] worldPos, String facing, int width, int height, String connectionKind) {

        public UnconnectedAnchor(int nodeId, String typeId, String anchorId, String policy,
                int[] worldPos, String facing, int width, int height) {
            this(nodeId, typeId, anchorId, policy, worldPos, facing, width, height, "walkway");
        }
    }

    public record Layout(List<RoomPlacement> rooms, List<CorridorRun> corridors,
            List<LinkRecord> links, List<UnconnectedAnchor> unconnected, int attempts,
            List<CorridorPlacement> corridorNodes) {

        public Layout(List<RoomPlacement> rooms, List<CorridorRun> corridors,
                List<LinkRecord> links, List<UnconnectedAnchor> unconnected, int attempts) {
            this(rooms, corridors, links, unconnected, attempts, List.of());
        }

        /** 全部可展开节点: 房间在前, 走廊在后, 顺序稳定便于指纹与校验遍历。 */
        public List<Node> nodes() {
            List<Node> all = new ArrayList<>(rooms.size() + corridorNodes.size());
            all.addAll(rooms);
            all.addAll(corridorNodes);
            return all;
        }

        /** 按 nodeId 查任意节点 (房间或走廊); 查不到返回 null。 */
        public Node nodeOf(int nodeId) {
            for (RoomPlacement room : rooms) {
                if (room.nodeId() == nodeId) {
                    return room;
                }
            }
            for (CorridorPlacement corridor : corridorNodes) {
                if (corridor.nodeId() == nodeId) {
                    return corridor;
                }
            }
            return null;
        }

        /**
         * 该房间所在层。
         *
         * <p>楼层概念已从生成逻辑彻底移除, 层只作为藏宝图展示用的高度序号: 由房间实际
         * Y 坐标排序得出, 同一 Y 即同一层。不再参与任何生成判定。
         */
        public int floorOf(int nodeId) {
            java.util.TreeSet<Integer> heights = new java.util.TreeSet<>();
            for (RoomPlacement room : rooms) {
                heights.add(room.originY());
            }
            for (RoomPlacement room : rooms) {
                if (room.nodeId() == nodeId) {
                    int level = 1;
                    for (Integer height : heights) {
                        if (height.equals(room.originY())) {
                            return level;
                        }
                        level++;
                    }
                }
            }
            return 1;
        }
    }

    private Placement() {
    }
}
