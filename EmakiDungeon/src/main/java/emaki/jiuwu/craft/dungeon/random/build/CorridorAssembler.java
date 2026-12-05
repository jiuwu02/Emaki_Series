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

public final class CorridorAssembler {

    private CorridorAssembler() {
    }

    public static boolean isStraightCorridor(TemplateMeta meta) {
        return meta != null
                && TemplateModel.TYPE_CORRIDOR.equals(meta.structureType())
                && meta.anchors().size() >= 2;
    }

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

    private static Transforms.Variant variantOf(CorridorRun run) {
        return run.variant() == null ? new Transforms.Variant(0, false) : run.variant();
    }

    private static int[] originOf(CorridorRun run, TemplateMeta meta, Transforms.Variant variant) {
        CorridorRun.Entry entry = run.entry();
        if (entry == null) {
            return null;
        }
        int[] entryLocal = Transforms.transform(meta, variant, entry.x(), entry.y(), entry.z());
        return new int[] {run.cells().get(0).x() - entryLocal[0],
                run.cells().get(0).y() + 1 - entryLocal[1],
                run.cells().get(0).z() - entryLocal[2]};
    }
}
