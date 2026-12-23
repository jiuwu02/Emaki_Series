package emaki.jiuwu.craft.structure.generate;

import emaki.jiuwu.craft.corelib.api.scheduling.TaskToken;
import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.structure.EmakiStructurePlugin;
import emaki.jiuwu.craft.structure.config.AppConfig;
import emaki.jiuwu.craft.structure.rollback.GenerationJournal;
import emaki.jiuwu.craft.structure.rollback.RollbackService;
import emaki.jiuwu.craft.structure.template.StructureTemplate;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import java.util.logging.Level;

public final class GenerationService {

    private static final int BATCH_SIZE = 512;

    public record Request(World world,
                          StructureTemplate template,
                          int anchorX,
                          int anchorY,
                          int anchorZ,
                          StructureFacing facing,
                          CommandSender initiator) {

        public String initiatorName() {
            return initiator.getName();
        }
    }

    public record Rejection(String reasonKey, Map<String, Object> placeholders) {
    }

    private final EmakiStructurePlugin plugin;
    private final EmakiScheduling dispatcher;
    private final GenerationScheduler scheduler;
    private final GenerationFinalizer finalizer;
    private final RollbackService rollbackService;
    private final Supplier<AppConfig> config;

    public GenerationService(EmakiStructurePlugin plugin,
            EmakiScheduling dispatcher,
            GenerationScheduler scheduler,
            GenerationFinalizer finalizer,
            RollbackService rollbackService,
            Supplier<AppConfig> config) {
        this.plugin = plugin;
        this.dispatcher = dispatcher;
        this.scheduler = scheduler;
        this.finalizer = finalizer;
        this.rollbackService = rollbackService;
        this.config = config;
    }

    public Optional<Rejection> start(Request request) {
        StructureTemplate template = request.template();
        World world = request.world();
        int newSizeX = TemplateTransform.transformedSizeX(template.sizeX(), template.sizeZ(), request.facing());
        int newSizeZ = TemplateTransform.transformedSizeZ(template.sizeX(), template.sizeZ(), request.facing());
        debug("place_start", Map.of(
                "template", template.id(),
                "template_size", template.sizeX() + "x" + template.sizeY() + "x" + template.sizeZ(),
                "transformed_size", newSizeX + "x" + template.sizeY() + "x" + newSizeZ,
                "anchor", request.anchorX() + "," + request.anchorY() + "," + request.anchorZ(),
                "facing", request.facing().configValue(),
                "world", world == null ? "null" : world.getName(),
                "ground_mode", String.valueOf(config.get().generate().groundMode()),
                "recovering", rollbackService.recovering()));
        if (rollbackService.recovering()) {
            debug("place_rejected", Map.of(
                    "template", template.id(),
                    "reason", "error.generate.recovering",
                    "detail", "-"));
            return Optional.of(new Rejection("error.generate.recovering", Map.of()));
        }
        AppConfig.GenerateSettings settings = config.get().generate();
        if (newSizeX > settings.sizeLimitX() || template.sizeY() > settings.sizeLimitY()
                || newSizeZ > settings.sizeLimitZ()) {
            debug("place_rejected", Map.of(
                    "template", template.id(),
                    "reason", "error.generate.rejected_by_limit",
                    "detail", "transformed=" + newSizeX + "x" + template.sizeY() + "x"
                            + newSizeZ + " limit=" + settings.sizeLimitX() + "x"
                            + settings.sizeLimitY() + "x" + settings.sizeLimitZ()));
            return Optional.of(new Rejection("error.generate.rejected_by_limit",
                    Map.of("template", template.id())));
        }
        if (!WorldBounds.contains(world, request.anchorX(), request.anchorY(), request.anchorZ())
                || !WorldBounds.contains(world,
                        request.anchorX() + newSizeX - 1,
                        request.anchorY() + template.sizeY() - 1,
                        request.anchorZ() + newSizeZ - 1)) {
            debug("place_rejected", Map.of(
                    "template", template.id(),
                    "reason", "error.generate.out_of_bounds",
                    "detail", "anchor=" + request.anchorX() + "," + request.anchorY() + ","
                            + request.anchorZ()
                            + " farCorner=" + (request.anchorX() + newSizeX - 1) + ","
                            + (request.anchorY() + template.sizeY() - 1) + ","
                            + (request.anchorZ() + newSizeZ - 1)
                            + " detail=" + WorldBounds.describe(world, request.anchorX(),
                                    request.anchorY(), request.anchorZ())));
            return Optional.of(new Rejection("error.generate.out_of_bounds",
                    Map.of("detail", WorldBounds.describe(world, request.anchorX(),
                            request.anchorY(), request.anchorZ()))));
        }
        List<RegionBatch.Write> writes = planWrites(template, request);
        if (writes.isEmpty()) {
            debug("place_rejected", Map.of(
                    "template", template.id(),
                    "reason", "error.export.no_blocks",
                    "detail", "volume=" + template.volume()
                            + " blockCount=" + template.blockCount()));
            return Optional.of(new Rejection("error.export.no_blocks", Map.of("count", 0)));
        }
        Map<Long, List<RegionBatch.Write>> regions = groupByRegion(writes);
        debug("place_planned", Map.of(
                "template", template.id(),
                "writes", writes.size(),
                "regions", regions.size()));
        if (settings.groundMode() == AppConfig.GroundMode.KEEP) {
            submit(request, writes, regions);
            return Optional.empty();
        }
        verifyGround(request, settings, regions, writes);
        return Optional.empty();
    }

    private List<RegionBatch.Write> planWrites(StructureTemplate template, Request request) {
        List<RegionBatch.Write> writes = new ArrayList<>();
        StructureFacing facing = request.facing();
        for (int y = 0; y < template.sizeY(); y++) {
            for (int z = 0; z < template.sizeZ(); z++) {
                for (int x = 0; x < template.sizeX(); x++) {
                    BlockData local = template.blockAt(x, y, z);
                    if (local == null) {
                        continue;
                    }
                    Vector offset = TemplateTransform.localToWorld(x, y, z,
                            template.sizeX(), template.sizeZ(), facing);
                    writes.add(new RegionBatch.Write(
                            request.anchorX() + offset.getBlockX(),
                            request.anchorY() + offset.getBlockY(),
                            request.anchorZ() + offset.getBlockZ(),
                            TemplateTransform.apply(local, facing)));
                }
            }
        }
        return writes;
    }

    private record ColumnProbe(int worldX, int worldZ, int surfaceY) {
    }

    private static Map<Long, List<RegionBatch.Write>> groupByRegion(List<RegionBatch.Write> writes) {
        Map<Long, List<RegionBatch.Write>> regions = new LinkedHashMap<>();
        for (RegionBatch.Write write : writes) {
            long key = regionKey(write.x(), write.z());
            regions.computeIfAbsent(key, ignored -> new ArrayList<>()).add(write);
        }
        return regions;
    }

    private static long regionKey(int x, int z) {
        return ((long) (x >> 4) << 32) | ((z >> 4) & 0xFFFFFFFFL);
    }

    private static List<ColumnProbe> collectProbes(List<RegionBatch.Write> writes) {
        int bottomY = Integer.MAX_VALUE;
        for (RegionBatch.Write write : writes) {
            if (write.data().getMaterial().isAir()) {
                continue;
            }
            if (write.y() < bottomY) {
                bottomY = write.y();
            }
        }
        if (bottomY == Integer.MAX_VALUE) {
            return List.of();
        }
        Map<Long, ColumnProbe> perColumn = new LinkedHashMap<>();
        for (RegionBatch.Write write : writes) {
            if (write.data().getMaterial().isAir() || write.y() != bottomY) {
                continue;
            }
            long key = ((long) write.x() << 32) | (write.z() & 0xFFFFFFFFL);
            perColumn.putIfAbsent(key, new ColumnProbe(write.x(), write.z(), bottomY));
        }
        return new ArrayList<>(perColumn.values());
    }

    private static Map<Long, List<ColumnProbe>> probesByRegion(List<RegionBatch.Write> writes) {
        Map<Long, List<ColumnProbe>> grouped = new LinkedHashMap<>();
        for (ColumnProbe probe : collectProbes(writes)) {
            long key = regionKey(probe.worldX(), probe.worldZ());
            grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(probe);
        }
        return grouped;
    }

    private void verifyGround(Request request, AppConfig.GenerateSettings settings,
            Map<Long, List<RegionBatch.Write>> regions, List<RegionBatch.Write> writes) {
        Map<Long, List<ColumnProbe>> probes = probesByRegion(writes);
        List<CompletableFuture<Boolean>> checks = new ArrayList<>();
        for (List<ColumnProbe> regionProbes : probes.values()) {
            ColumnProbe head = regionProbes.get(0);
            CompletableFuture<Boolean> check = new CompletableFuture<>();
            Location probeLocation = new Location(request.world(), head.worldX(), head.surfaceY(), head.worldZ());
            if (!dispatchAtLocation(probeLocation, () -> {
                GroundGuard.Verdict verdict = GroundGuard.Verdict.SUPPORTED;
                for (ColumnProbe probe : regionProbes) {
                    verdict = GroundGuard.ensure(request.world(), probe.worldX(),
                            probe.surfaceY(), probe.worldZ(), settings.groundMode());
                    if (verdict != GroundGuard.Verdict.SUPPORTED) {
                        break;
                    }
                }
                check.complete(verdict == GroundGuard.Verdict.SUPPORTED);
            })) {
                check.complete(Boolean.FALSE);
            }
            checks.add(check);
        }
        CompletableFuture.allOf(checks.toArray(CompletableFuture[]::new))
                .whenComplete((ignored, failure) ->
                        settleGround(request, regions, writes, failure, checks, probes.size()));
    }

    private void settleGround(Request request, Map<Long, List<RegionBatch.Write>> regions,
            List<RegionBatch.Write> writes, Throwable failure, List<CompletableFuture<Boolean>> checks,
            int probedRegions) {
        boolean supported = failure == null && checks.stream()
                .allMatch(future -> Boolean.TRUE.equals(future.getNow(Boolean.FALSE)));
        debug("place_ground", Map.of(
                "template", request.template().id(),
                "supported", supported,
                "probed_regions", probedRegions,
                "failed_checks", checks.stream()
                        .filter(future -> !Boolean.TRUE.equals(future.getNow(Boolean.FALSE))).count(),
                "failure", failure == null ? "none" : String.valueOf(failure.getMessage())));
        try {
            var scheduled = dispatcher.runGlobal(plugin, () -> {
                if (supported) {
                    submit(request, writes, regions);
                    return;
                }
                UUID groundCheckId = request.initiator() instanceof Player player
                        ? player.getUniqueId() : null;
                plugin.debugLogger().log("structure", groundCheckId, "ground_skipped", Map.of(
                        "columns", probedRegions,
                        "template", request.template().id(),
                        "initiator", request.initiatorName()));
                finalizer.reportRejection(request, new Rejection(
                        "error.generate.ground_unsupported", Map.of()));
            });
            if (scheduled == null || scheduled.cancelled()) {
                debug("place_error", Map.of("step", "settleGround", "detail", "global dispatch unavailable"));
                LogTags.send(plugin, null, Level.WARNING, "generate.precheck_callback_submit_failed", Map.of("error", "调度 facade 不可用"));
            }
        } catch (RuntimeException exception) {
            debug("place_error", Map.of(
                    "step", "settleGround",
                    "detail", "type=" + exception.getClass().getSimpleName()
                            + " message=" + exception.getMessage()));
            LogTags.send(plugin, null, Level.WARNING, "generate.precheck_callback_submit_failed", Map.of("error", exception.getMessage()));
        }
    }

    private boolean dispatchAtLocation(Location location, Runnable task) {
        try {
            var token = dispatcher.runAtLocation(plugin, location, task);
            boolean dispatched = token != null && !token.cancelled();
            if (!dispatched) {
                debug("place_error", Map.of(
                        "step", "ground_dispatch",
                        "detail", "location=" + location.getBlockX() + "," + location.getBlockY()
                                + "," + location.getBlockZ()
                                + " token=" + (token == null ? "null" : "unavailable")));
            }
            return dispatched;
        } catch (RuntimeException exception) {
            debug("place_error", Map.of(
                    "step", "ground_dispatch",
                    "detail", "type=" + exception.getClass().getSimpleName()
                            + " message=" + exception.getMessage()));
            LogTags.send(plugin, null, Level.WARNING, "generate.precheck_task_submit_failed", Map.of("error", exception.getMessage()));
            return false;
        }
    }

    private void submit(Request request, List<RegionBatch.Write> writes, Map<Long, List<RegionBatch.Write>> regions) {
        GenerationJournal journal;
        try {
            journal = rollbackService.open(UUID.randomUUID().toString());
        } catch (IOException exception) {
            debug("place_error", Map.of(
                    "step", "journal_open",
                    "detail", "template=" + request.template().id()
                            + " type=" + exception.getClass().getSimpleName()
                            + " message=" + exception.getMessage()));
            LogTags.send(plugin, null, Level.WARNING, "generate.journal_create_failed", Map.of("error", exception.getMessage()));
            finalizer.reportRejection(request, new Rejection("error.generate.journal_failed",
                    Map.of("error", String.valueOf(exception.getMessage()))));
            return;
        }
        long startedNanos = System.nanoTime();
        AtomicLong overwritten = new AtomicLong();
        List<ChunkBatch> batches = new ArrayList<>();
        int sliceSize = Math.max(1, Math.min(BATCH_SIZE,
                config.get().generate().maxBlocksPerTick() / 4));
        for (List<RegionBatch.Write> regionWrites : regions.values()) {
            for (int start = 0; start < regionWrites.size(); start += sliceSize) {
                List<RegionBatch.Write> slice = regionWrites.subList(start,
                        Math.min(start + sliceSize, regionWrites.size()));
                RegionBatch.Write head = slice.get(0);
                Location location = new Location(request.world(), head.x(), head.y(), head.z());
                batches.add(new RegionBatch(request.world(), location, List.copyOf(slice),
                        overwritten, journal));
            }
        }
        GenerationJob job = new GenerationJob(request.template().id(), batches.size(),
                settled -> finalizer.onSettled(request, settled, overwritten, startedNanos));
        job.attachJournal(journal);
        scheduler.submit(job, batches);
        debug("place_submit", Map.of(
                "template", request.template().id(),
                "batches", batches.size(),
                "slice_size", sliceSize,
                "regions", regions.size(),
                "writes", writes.size()));
        UUID initiatorId = request.initiator() instanceof Player player
                ? player.getUniqueId() : null;
        plugin.debugLogger().log("structure", initiatorId, "generate_start", Map.of(
                "template", request.template().id(),
                "facing", request.facing().configValue(),
                "x", request.anchorX(),
                "y", request.anchorY(),
                "z", request.anchorZ(),
                "blocks", writes.size(),
                "initiator", request.initiatorName()));
    }

    private void debug(String langKey, Map<String, ?> replacements) {
        var logger = plugin.debugLogger();
        if (logger == null || !logger.shouldLog("structure", (UUID) null)) {
            return;
        }
        logger.log("structure", (UUID) null, langKey, replacements);
    }
}
