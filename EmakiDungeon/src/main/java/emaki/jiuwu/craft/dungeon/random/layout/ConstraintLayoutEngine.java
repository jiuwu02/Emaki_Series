package emaki.jiuwu.craft.dungeon.random.layout;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.LongPredicate;
import java.util.function.Predicate;

import emaki.jiuwu.craft.dungeon.random.build.CorridorAssembler;
import emaki.jiuwu.craft.dungeon.random.config.RandomConfig;
import emaki.jiuwu.craft.dungeon.random.gen.Assigner;
import emaki.jiuwu.craft.dungeon.random.gen.Seeds;
import emaki.jiuwu.craft.dungeon.random.layout.Placement.CorridorCell;
import emaki.jiuwu.craft.dungeon.random.layout.Placement.CorridorRun;
import emaki.jiuwu.craft.dungeon.random.layout.Placement.Layout;
import emaki.jiuwu.craft.dungeon.random.layout.Placement.LinkRecord;
import emaki.jiuwu.craft.dungeon.random.layout.Placement.RoomPlacement;
import emaki.jiuwu.craft.dungeon.random.layout.Placement.UnconnectedAnchor;
import emaki.jiuwu.craft.dungeon.random.model.Mask;
import emaki.jiuwu.craft.dungeon.random.model.TemplateMeta;
import emaki.jiuwu.craft.dungeon.random.model.TemplateModel;
import emaki.jiuwu.craft.dungeon.random.model.TemplateModel.DoorAnchor;

public final class ConstraintLayoutEngine {

    public interface Trace {
        default void onStart(long seed, int targetRooms, int templateCount) {
        }

        default void onChoosePort(int nodeId, String typeId, String anchorId, int candidates) {
        }

        default void onApply(int parentNodeId, String parentAnchor, int childNodeId, String childType,
                String form) {
        }

        default void onUndo(int childNodeId, String reason) {
        }

        default void onFinish(boolean success, String failure, int searchStates) {
        }

        default void onPrune(int nodeId, String anchorId, String reason) {
        }
    }

    public record Result(Layout layout, String failure, int searchStates) {
        public Result {
            if (failure == null || failure.isBlank()) {
                failure = "search-exhausted";
            }
        }
    }

    public Result generate(long seed, int roomCount, Map<String, TemplateMeta> metas,
            List<Assigner.TemplateOption> options, List<Assigner.MandatoryRule> rules,
            RandomConfig config, RandomConfig.Limits limits, int baseY) {
        return generate(seed, roomCount, metas, options, rules, config, limits, baseY, null);
    }

    public Result generate(long seed, int roomCount, Map<String, TemplateMeta> metas,
            List<Assigner.TemplateOption> options, List<Assigner.MandatoryRule> rules,
            RandomConfig config, RandomConfig.Limits limits, int baseY, Trace trace) {
        return generate(seed, roomCount, metas, options, rules, config, limits, baseY, trace, false, () -> false);
    }

    public Result generate(long seed, int roomCount, Map<String, TemplateMeta> metas,
            List<Assigner.TemplateOption> options, List<Assigner.MandatoryRule> rules,
            RandomConfig config, RandomConfig.Limits limits, int baseY, Trace trace,
            boolean legacyTrace, BooleanSupplier cancelled) {
        Search search = new Search(seed, Math.max(1, roomCount), metas, options, rules, config, limits,
                baseY, trace, legacyTrace, cancelled);
        return search.run();
    }

    private record Expansion(Placement.Node parent, DoorAnchor parentAnchor,
            Placement.Node child, DoorAnchor childAnchor, CorridorRun corridor,
            String form, int heightDiff, boolean loop, double weight, boolean parentIsPort,
            int portEdgeIndex) {

        Expansion(Placement.Node parent, DoorAnchor parentAnchor,
                Placement.Node child, DoorAnchor childAnchor, CorridorRun corridor,
                String form, int heightDiff, boolean loop, double weight) {
            this(parent, parentAnchor, child, childAnchor, corridor, form, heightDiff, loop, weight,
                    false, -1);
        }
    }

    private record Port(Placement.Node node, DoorAnchor anchor, List<Expansion> expansions,
            double[] rolls) {
    }

    private record Ranked(Expansion expansion, double score) {
    }

    private record Undo(Placement.Node addedNode, LinkRecord link, CorridorRun corridor,
            String firstPort, String secondPort, boolean addedFirstPort, boolean addedSecondPort,
            String typeId, int oldCount,
            List<Long> roomCells, List<Long> corridorCells,
            int portEdgeIndex, List<String> oldPorts) {

        Undo(Placement.Node addedNode, LinkRecord link, CorridorRun corridor,
                String firstPort, String secondPort, boolean addedFirstPort, boolean addedSecondPort,
                String typeId, int oldCount, List<Long> roomCells, List<Long> corridorCells) {
            this(addedNode, link, corridor, firstPort, secondPort, addedFirstPort, addedSecondPort,
                    typeId, oldCount, roomCells, corridorCells, -1, List.of());
        }
    }

    private static final class Search {
        private final Random random;
        private final long seed;
        private final boolean legacyTrace;
        private final BooleanSupplier cancelled;
        private final int targetRooms;
        private final Map<String, TemplateMeta> metas;
        private final List<Assigner.TemplateOption> options;
        private final List<Assigner.MandatoryRule> rules;
        private final RandomConfig config;
        private final int baseY;
        private final List<RoomPlacement> rooms = new ArrayList<>();
        private final Map<Integer, RoomPlacement> byId = new LinkedHashMap<>();
        private final List<LinkRecord> links = new ArrayList<>();
        private final List<CorridorRun> corridors = new ArrayList<>();
        private final Map<Long, Integer> occupied = new HashMap<>();
        private final Set<Long> corridorCells = new HashSet<>();
        private final Set<String> usedPorts = new HashSet<>();
        private final Map<Integer, Integer> usedDoorCounts = new HashMap<>();
        private final Map<TemplateMeta, Map<DoorCompatibility, List<DoorAnchor>>> doorBuckets = new IdentityHashMap<>();
        private final Set<String> linkedPairs = new HashSet<>();
        private final Map<String, Integer> counts = new HashMap<>();
        private final List<Assigner.TemplateOption> corridorOptions = new ArrayList<>();
        private int searchStates;
        private int evaluations;
        private int workUnits;
        private String failure = "";
        private boolean terminal;
        private final long deadline;
        private final Trace trace;

        private Search(long seed, int targetRooms, Map<String, TemplateMeta> metas,
                List<Assigner.TemplateOption> options, List<Assigner.MandatoryRule> rules,
                RandomConfig config, RandomConfig.Limits limits, int baseY, Trace trace,
                boolean legacyTrace, BooleanSupplier cancelled) {
            this.trace = trace;
            this.seed = seed;
            this.legacyTrace = legacyTrace;
            this.cancelled = cancelled;
            this.random = new Random(Seeds.mix(seed, 0x4C41594F5554L));
            this.targetRooms = targetRooms;
            this.metas = metas;
            this.options = options;
            this.rules = rules;
            this.config = config;
            this.baseY = baseY;
            this.deadline = System.nanoTime() + Math.max(1, limits.computeBudgetMs()) * 1_000_000L;
        }

        private boolean stopped() {
            if (!terminal && (System.nanoTime() - deadline >= 0 || cancelled.getAsBoolean())) {
                failure = "budget";
                terminal = true;
            }
            return terminal;
        }

        private boolean checkWork() {
            return terminal || (++workUnits & 255) == 0 && stopped();
        }

        private void prepareOptions() {
            for (Assigner.TemplateOption option : options) {
                if (checkWork()) {
                    return;
                }
                counts.put(option.typeId(), 0);
            }
            collectCorridorOptions();
        }

        private void collectCorridorOptions() {
            String configured = config.corridor.templateRef();
            if (configured != null && !configured.isBlank()) {
                TemplateMeta meta = metas.get(configured);
                if (meta != null && TemplateModel.TYPE_CORRIDOR.equals(meta.structureType())) {
                    corridorOptions.add(new Assigner.TemplateOption(configured, meta.tags(),
                            Math.max(1, meta.weight()), 0, 0, meta.anchors().size()));
                }
                return;
            }
            for (Map.Entry<String, TemplateMeta> entry : metas.entrySet()) {
                if (checkWork()) {
                    return;
                }
                TemplateMeta meta = entry.getValue();
                if (!TemplateModel.TYPE_CORRIDOR.equals(meta.structureType())) {
                    continue;
                }
                RandomConfig.CorridorType registered = config.corridorTypes.get(entry.getKey());
                int weight = registered == null || registered.weight() == null
                        ? meta.weight() : registered.weight();
                if (weight <= 0) {
                    continue;
                }
                corridorOptions.add(new Assigner.TemplateOption(entry.getKey(), meta.tags(),
                        weight, 0, 0, meta.anchors().size()));
            }
            corridorOptions.sort((left, right) -> left.typeId().compareTo(right.typeId()));
        }

        private String pickCorridorTemplate() {
            if (corridorOptions.isEmpty()) {
                return null;
            }
            int total = 0;
            for (Assigner.TemplateOption option : corridorOptions) {
                total += Math.max(1, option.weight());
            }
            int roll = random.nextInt(total);
            for (Assigner.TemplateOption option : corridorOptions) {
                roll -= Math.max(1, option.weight());
                if (roll < 0) {
                    return option.typeId();
                }
            }
            return corridorOptions.get(corridorOptions.size() - 1).typeId();
        }

        private void traceFinish(boolean success, String failure) {
            if (trace != null) {
                trace.onFinish(success, failure, searchStates);
            }
        }

        private Result run() {
            if (stopped()) {
                return failed();
            }
            prepareOptions();
            List<RoomPlacement> roots = roots();
            if (stopped()) {
                return failed();
            }
            if (roots.isEmpty()) {
                failure = "no-root";
                return failed();
            }
            if (trace != null) {
                trace.onStart(legacyTrace ? random.nextLong() : seed, targetRooms, options.size());
            }
            roots = shuffledRoots(roots);
            for (RoomPlacement root : roots) {
                if (stopped()) {
                    break;
                }
                rooms.add(root);
                byId.put(root.nodeId(), root);
                counts.merge(root.typeId(), 1, Integer::sum);
                occupy(root);
                if (search()) {
                    Layout layout = finish();
                    if (stopped()) {
                        break;
                    }
                    traceFinish(true, "");
                    return new Result(layout, "", searchStates);
                }
                clear();
                if (stopped()) {
                    break;
                }
            }
            return failed();
        }

        private Result failed() {
            String reason = failure.isBlank() ? "search-exhausted" : failure;
            traceFinish(false, reason);
            return new Result(null, reason, searchStates);
        }

        private List<Expansion> dedupeExpansions(List<Expansion> source) {
            if (source.size() < 2) {
                return source;
            }
            Set<String> seen = new HashSet<>();
            List<Expansion> result = new ArrayList<>(source.size());
            for (Expansion expansion : source) {
                if (checkWork()) {
                    return List.of();
                }
                String key = expansion.parent().nodeId() + "/" + expansion.parentAnchor().id()
                        + "->" + expansion.child().nodeId() + "@" + expansion.child().originX()
                        + "," + expansion.child().originY() + "," + expansion.child().originZ()
                        + "/" + expansion.form();
                if (seen.add(key)) {
                    result.add(expansion);
                }
            }
            return result;
        }

        private void clear() {
            rooms.clear();
            byId.clear();
            links.clear();
            corridors.clear();
            occupied.clear();
            corridorCells.clear();
            usedPorts.clear();
            usedDoorCounts.clear();
            linkedPairs.clear();
            counts.replaceAll((key, value) -> 0);
        }

        private boolean search() {
            if (stopped()) {
                return false;
            }
            if (roomCount() == targetRooms) {
                return validFinal() && !stopped();
            }
            if (roomCount() > targetRooms || nodesExceeded()) {
                return false;
            }
            if (remainingRoomNeed() > remainingRoomSlots()) {
                failure = "mandatory-capacity";
                return false;
            }
            Port port = choosePort();
            if (stopped()) {
                return false;
            }
            if (port == null) {
                if (trace != null) {
                    trace.onPrune(-1, "", "no-compatible-anchor");
                }
                failure = lastLinkRuleReject.isEmpty()
                        ? "no-compatible-anchor" : "link-rule:" + lastLinkRuleReject;
                return false;
            }
            List<Expansion> candidates = dedupeExpansions(ranked(port));
            for (Expansion expansion : candidates) {
                if (stopped()) {
                    return false;
                }
                if (searchStates >= config.spatial.maxSearchStates()) {
                    failure = "search-exhausted";
                    terminal = true;
                    return false;
                }
                searchStates++;
                Undo undo = apply(expansion);
                if (search()) {
                    return true;
                }
                undo(undo);
                if (terminal) {
                    return false;
                }
            }
            return false;
        }

        private Port choosePort() {
            Port best = null;
            Set<String> forced = forcedTypes(remainingRoomSlots());
            for (RoomPlacement node : rooms) {
                for (DoorAnchor anchor : node.meta().anchors()) {
                    if (stopped()) {
                        return null;
                    }
                    String key = roomPortKey(node.nodeId(), anchor.id());
                    if (usedPorts.contains(key)) {
                        if (trace != null) {
                            trace.onPrune(node.nodeId(), anchor.id(), "port-used");
                        }
                        continue;
                    }
                    List<Expansion> candidates = constrained(expansions(node, anchor), forced);
                    if (terminal) {
                        return null;
                    }
                    if (candidates.isEmpty()) {
                        if (trace != null) {
                            trace.onPrune(node.nodeId(), anchor.id(), "no-candidates");
                        }
                        continue;
                    }
                    best = consider(best, node, anchor, candidates);
                }
            }
            for (CorridorRun run : corridors) {
                TemplateMeta corridorMeta = run.templateId() == null ? null : metas.get(run.templateId());
                if (corridorMeta == null) {
                    continue;
                }
                for (String portId : run.ports()) {
                    if (stopped()) {
                        return null;
                    }
                    DoorAnchor anchor = corridorMeta.anchor(portId);
                    if (anchor == null || usedPorts.contains(corridorPortKey(run.edgeIndex(), portId))) {
                        if (trace != null) {
                            trace.onPrune(portNodeKey(run.edgeIndex()), portId, "port-used");
                        }
                        continue;
                    }
                    List<Expansion> candidates = constrained(portExpansions(run, corridorMeta, anchor), forced);
                    if (terminal) {
                        return null;
                    }
                    if (candidates.isEmpty()) {
                        if (trace != null) {
                            trace.onPrune(portNodeKey(run.edgeIndex()), portId, "no-candidates");
                        }
                        continue;
                    }
                    best = consider(best, candidates.getFirst().parent(), anchor, candidates);
                }
            }
            if (best != null && trace != null) {
                trace.onChoosePort(best.node().nodeId(), best.node().typeId(),
                        best.anchor().id(), best.expansions().size());
            }
            return best;
        }

        private Placement.Node portView(CorridorRun run, TemplateMeta corridorMeta, DoorAnchor anchor) {
            int[] origin = CorridorAssembler.placementOf(run, corridorMeta);
            Transforms.Variant variant = run.variant() == null ? new Transforms.Variant(0, false) : run.variant();
            int originX = origin == null ? run.cells().get(0).x() : origin[0];
            int originY = origin == null ? run.cells().get(0).y() + 1 : origin[1];
            int originZ = origin == null ? run.cells().get(0).z() : origin[2];
            return new CorridorPortView(portNodeKey(run.edgeIndex()), run.templateId(), corridorMeta, variant,
                    originX, originY, originZ);
        }

        private int portNodeKey(int edgeIndex) {
            return -edgeIndex - 1;
        }

        private List<Expansion> constrained(List<Expansion> input, Set<String> forcedTypes) {
            if (input.isEmpty() || terminal) {
                return List.of();
            }
            List<Expansion> result = new ArrayList<>();
            for (Expansion expansion : input) {
                if (checkWork()) {
                    return List.of();
                }
                if (!expansion.loop() && !forcedTypes.isEmpty()
                        && !forcedTypes.contains(expansion.child().typeId())) {
                    continue;
                }
                if (!linkRulesSatisfied(expansion)) {
                    continue;
                }
                result.add(expansion);
            }
            return result;
        }

        private String lastLinkRuleReject = "";

        private boolean linkRulesSatisfied(Expansion expansion) {
            if (config.linkRules.isEmpty()) {
                return true;
            }
            return linkRulesAllow(expansion, expansion.parent(), expansion.parentAnchor(),
                    expansion.child(), true)
                    && linkRulesAllow(expansion, expansion.child(), expansion.childAnchor(),
                    expansion.parent(), false);
        }

        private boolean linkRulesAllow(Expansion expansion, Placement.Node fromNode, DoorAnchor fromDoor,
                Placement.Node toNode, boolean forward) {
            for (RandomConfig.LinkRule rule : config.linkRules.values()) {
                if (!rule.appliesTo(fromNode.typeId(), fromNode.meta().tags(), fromDoor.id())) {
                    continue;
                }
                if (!ruleAllowsExpansion(rule, expansion, toNode)) {
                    lastLinkRuleReject = rule.id();
                    return false;
                }
            }
            return true;
        }

        private boolean ruleAllowsExpansion(RandomConfig.LinkRule rule, Expansion expansion,
                Placement.Node toNode) {
            CorridorRun corridor = expansion.corridor();
            boolean viaCorridor = corridor != null;
            boolean direct = "direct".equals(expansion.form());
            switch (rule.kind()) {
                case RandomConfig.LinkRule.KIND_CORRIDOR -> {
                    if (!viaCorridor) {
                        return false;
                    }
                    if (!rule.corridorTypes().isEmpty()
                            && (corridor.templateId() == null
                            || !rule.corridorTypes().contains(corridor.templateId()))) {
                        return false;
                    }
                    return rule.allowsRoom(toNode.typeId(), toNode.meta().tags());
                }
                case RandomConfig.LinkRule.KIND_DIRECT -> {
                    if (!direct) {
                        return false;
                    }
                    return rule.allowsRoom(toNode.typeId(), toNode.meta().tags());
                }
                default -> {
                    return rule.allowsRoom(toNode.typeId(), toNode.meta().tags());
                }
            }
        }

        private int priorityOf(String typeId) {
            RandomConfig.RoomType type = config.roomTypes.get(typeId);
            return type == null ? 0 : type.priority();
        }

        private Set<String> forcedTypes(int remaining) {
            if (remaining <= 0) {
                return Set.of();
            }
            Set<String> forced = new LinkedHashSet<>();
            for (Assigner.TemplateOption option : options) {
                if (!isRoom(option.typeId())) {
                    continue;
                }
                int count = counts.getOrDefault(option.typeId(), 0);
                if (option.minCount() - count >= remaining) {
                    forced.add(option.typeId());
                }
            }
            for (Assigner.MandatoryRule rule : rules) {
                int count = mandatoryCount(rule);
                int need = Math.max(1, rule.minCount()) - count;
                if (need >= remaining) {
                    for (Assigner.TemplateOption option : options) {
                        if (isRoom(option.typeId()) && option.carries(rule.tag())) {
                            forced.add(option.typeId());
                        }
                    }
                }
            }
            return forced;
        }

        private int remainingRoomNeed() {
            int total = 0;
            for (Assigner.TemplateOption option : options) {
                if (isRoom(option.typeId())) {
                    total += Math.max(0, option.minCount() - counts.getOrDefault(option.typeId(), 0));
                }
            }
            for (Assigner.MandatoryRule rule : rules) {
                total += Math.max(0, Math.max(1, rule.minCount()) - mandatoryCount(rule));
            }
            return total;
        }

        private int remainingRoomSlots() {
            return targetRooms - roomCount();
        }

        private List<RoomPlacement> roots() {
            List<RoomPlacement> result = new ArrayList<>();
            for (Assigner.TemplateOption option : options) {
                if (checkWork()) {
                    return List.of();
                }
                if (!isRoom(option.typeId()) || option.weight() <= 0 && option.minCount() <= 0) {
                    continue;
                }
                TemplateMeta meta = metas.get(option.typeId());
                if (meta == null || meta.anchors().isEmpty() && targetRooms > 1) {
                    continue;
                }
                if (!rootEligible(option)) {
                    continue;
                }
                for (Transforms.Variant variant : variants(meta)) {
                    result.add(new RoomPlacement(0, option.typeId(), meta, variant, 0, baseY, 0));
                }
            }
            return result;
        }

        private boolean rootEligible(Assigner.TemplateOption option) {
            for (Assigner.MandatoryRule rule : rules) {
                if ("root".equals(rule.placementRule()) && rule.minCount() > 0
                        && !option.carries(rule.tag())) {
                    return false;
                }
            }
            return true;
        }

        private List<DoorAnchor> compatibleDoors(TemplateMeta meta, DoorCompatibility type) {
            Map<DoorCompatibility, List<DoorAnchor>> buckets = doorBuckets.get(meta);
            if (buckets == null) {
                buckets = new HashMap<>();
                for (DoorAnchor door : meta.anchors()) {
                    if (checkWork()) {
                        return List.of();
                    }
                    buckets.computeIfAbsent(DoorCompatibility.from(door), key -> new ArrayList<>()).add(door);
                }
                doorBuckets.put(meta, buckets);
            }
            return buckets.getOrDefault(type, List.of());
        }

        private List<Expansion> expansions(Placement.Node parent, DoorAnchor parentAnchor) {
            if (++evaluations > config.spatial.maxSearchStates() * 4) {
                failure = "search-exhausted";
                terminal = true;
                return List.of();
            }
            List<Expansion> result = new ArrayList<>();
            String facing = parent.anchorFacing(parentAnchor);
            int[] from = parent.anchorWorld(parentAnchor);
            DoorCompatibility type = DoorCompatibility.from(parentAnchor);
            boolean atLimit = usedDoorsOf(parent.nodeId()) >= maxDoorsFor(parent.meta());
            for (Assigner.TemplateOption option : options) {
                if (checkWork()) {
                    return List.of();
                }
                if (option.maxCount() > 0 && counts.getOrDefault(option.typeId(), 0) >= option.maxCount()) {
                    if (trace != null) {
                        trace.onPrune(parent.nodeId(), parentAnchor.id(),
                                "max-count " + option.typeId());
                    }
                    continue;
                }
                TemplateMeta childMeta = metas.get(option.typeId());
                if (childMeta == null || childMeta.mask() == null) {
                    if (trace != null) {
                        trace.onPrune(parent.nodeId(), parentAnchor.id(),
                                "no-mask " + option.typeId());
                    }
                    continue;
                }
                if (atLimit) {
                    continue;
                }
                List<DoorAnchor> doors = compatibleDoors(childMeta, type);
                if (doors.isEmpty()) {
                    continue;
                }
                for (Transforms.Variant variant : variants(childMeta)) {
                    for (DoorAnchor childAnchor : doors) {
                        if (checkWork()) {
                            return List.of();
                        }
                        if (config.spatial.verticalChance() <= 0 && (TemplateModel.isVertical(facing)
                                || hasVerticalDeclaration(parentAnchor, childAnchor))) {
                            continue;
                        }
                        if (TemplateModel.isVertical(facing)) {
                            addVertical(result, parent, parentAnchor, from, facing,
                                    childMeta, variant, childAnchor, option.weight());
                        } else if (!TemplateModel.isVertical(childAnchor.facing())) {
                            addHorizontal(result, parent, parentAnchor, from, facing,
                                    childMeta, variant, childAnchor, option.weight());
                        }
                    }
                }
            }
            if (!terminal && config.spatial.loopChance() > 0) {
                addLoops(result, parent, parentAnchor, from, facing, type);
            }
            return result;
        }

        private void addVertical(List<Expansion> result, Placement.Node parent, DoorAnchor parentAnchor,
                int[] from, String facing, TemplateMeta childMeta,
                Transforms.Variant variant, DoorAnchor childAnchor, int weight) {
            if (!TemplateModel.oppositeFacing(facing).equals(Transforms.transformFacing(variant, childAnchor.facing()))) {
                return;
            }
            int direction = TemplateModel.facingDy(facing);
            if (config.spatial.templateConnections()) {
                int delta = direction;
                int[] target = {from[0], from[1] + delta, from[2]};
                Placement.Node child = placeAt(rooms.size(), childMeta, variant, childAnchor, target);
                if (child != null && validRoom(child, parent, true)) {
                    result.add(new Expansion(parent, parentAnchor, child, childAnchor, null,
                            "template", delta, false, expansionWeight(weight, true)));
                }
            }
            if (config.spatial.proceduralConnections()) {
                int rise = 1 + Math.abs(valueOrZero(childAnchor.verticalDelta(), parentAnchor.verticalDelta()));
                if (rise > 0 && rise <= config.corridor.maxHeightDiff()) {
                    int length = Math.max(2, rise + 2);
                    int[][] directions = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                    for (int[] horizontal : directions) {
                        List<CorridorCell> path = new ArrayList<>();
                        int x = from[0];
                        int y = from[1] - 1;
                        int z = from[2];
                        for (int i = 0; i < rise + length; i++) {
                            if (checkWork()) {
                                return;
                            }
                            x += horizontal[0];
                            z += horizontal[1];
                            if (i < rise) {
                                y += direction;
                            }
                            path.add(new CorridorCell(x, y, z, true));
                        }
                        int[] target = {x + horizontal[0], y + 1, z + horizontal[1]};
                        Placement.Node child = placeAt(rooms.size(), childMeta, variant, childAnchor, target);
                        if (child == null || !validRoom(child, parent, false)
                                || !validPath(new CorridorRun(-1, List.copyOf(path), parentAnchor.width(),
                                        parentAnchor.height(), null), parent, child)) {
                            continue;
                        }
                        result.add(new Expansion(parent, parentAnchor, child, childAnchor,
                                new CorridorRun(-1, List.copyOf(path),
                                        parentAnchor.width(), parentAnchor.height(), null),
                                "staircase",
                                target[1] - from[1], false,
                                expansionWeight(weight, true)));
                    }
                }
            }
        }

        private void addHorizontal(List<Expansion> result, Placement.Node parent, DoorAnchor parentAnchor,
                int[] from, String facing, TemplateMeta childMeta,
                Transforms.Variant variant, DoorAnchor childAnchor, int weight) {
            String childFacing = Transforms.transformFacing(variant, childAnchor.facing());
            boolean straightAligned = TemplateModel.oppositeFacing(facing).equals(childFacing);
            String corridorId = config.corridor.templateRef();
            boolean corridorTemplateInPlay = (corridorId != null && !corridorId.isBlank())
                    || !corridorOptions.isEmpty();
            if (!straightAligned && !corridorTemplateInPlay) {
                return;
            }
            if (!straightAligned && !corridorAllowed(parentAnchor)) {
                return;
            }
            int[] directTarget = {from[0] + TemplateModel.facingDx(facing), from[1],
                    from[2] + TemplateModel.facingDz(facing)};
            Placement.Node direct = placeAt(rooms.size(), childMeta, variant, childAnchor, directTarget);
            if (config.corridor.directAllowed()
                    && direct != null && parentAnchor.verticalDelta() == null && childAnchor.verticalDelta() == null
                    && validRoom(direct, parent, true)) {
                result.add(new Expansion(parent, parentAnchor, direct, childAnchor, null,
                        "direct", 0, false, expansionWeight(weight, false)));
            }
            if (!corridorAllowed(parentAnchor)) {
                return;
            }
            int heightDiff = chooseHeight(parentAnchor, childAnchor);
            if (Math.abs(heightDiff) > config.corridor.maxHeightDiff()) {
                return;
            }
            String templateId = pickCorridorTemplate();
            TemplateMeta corridorMeta = templateId == null ? null : metas.get(templateId);
            int dx = TemplateModel.facingDx(facing);
            int dz = TemplateModel.facingDz(facing);
            int stairs = Math.abs(heightDiff);
            if (corridorMeta == null) {
                int length = Math.max(2, stairs + 2);
                List<CorridorCell> path = new ArrayList<>();
                int x = from[0];
                int y = from[1] - 1;
                int z = from[2];
                for (int i = 0; i < length + stairs; i++) {
                    if (checkWork()) {
                        return;
                    }
                    x += dx;
                    z += dz;
                    if (i < stairs) {
                        y += Integer.signum(heightDiff);
                    }
                    path.add(new CorridorCell(x, y, z, true));
                }
                int[] target = {x + dx, y + 1, z + dz};
                Placement.Node child = placeAt(rooms.size(), childMeta, variant, childAnchor, target);
                if (child != null && validRoom(child, parent, false)
                        && validPath(new CorridorRun(-1, List.copyOf(path), parentAnchor.width(),
                                parentAnchor.height(), null), parent, child)) {
                    result.add(new Expansion(parent, parentAnchor, child, childAnchor,
                            new CorridorRun(-1, List.copyOf(path), parentAnchor.width(),
                                    parentAnchor.height(), null),
                            "staircase", heightDiff, false,
                            expansionWeight(weight, stairs != 0)));
                }
                return;
            }
            Transforms.Variant corridorVariant = corridorVariantFor(corridorMeta, facing);
            if (corridorVariant == null) {
                return;
            }
            int[] entryWorld = {from[0] + dx, from[1] - 1, from[2] + dz};
            for (DoorAnchor entry : entryAnchorsOf(corridorMeta, corridorVariant, facing)) {
                for (DoorAnchor exit : exitAnchorsOf(corridorMeta, corridorVariant, facing, entry)) {
                    if (checkWork()) {
                        return;
                    }
                    Expansion expansion = corridorEdgeExpansion(parent, parentAnchor, childMeta, variant,
                            childAnchor, facing, entryWorld, corridorMeta, corridorVariant, entry, exit,
                            templateId, heightDiff, stairs,
                            expansionWeight(weight, stairs != 0));
                    if (expansion != null) {
                        result.add(expansion);
                    }
                }
            }
        }

        private Expansion corridorEdgeExpansion(Placement.Node parent, DoorAnchor parentAnchor,
                TemplateMeta childMeta, Transforms.Variant childVariant, DoorAnchor childAnchor,
                String facing, int[] entryWorld, TemplateMeta corridorMeta,
                Transforms.Variant corridorVariant, DoorAnchor entry, DoorAnchor exit,
                String templateId, int heightDiff, int stairs, double weight) {
            int[] entryLocal = Transforms.transform(corridorMeta, corridorVariant,
                    entry.x(), entry.y(), entry.z());
            int[] exitLocal = Transforms.transform(corridorMeta, corridorVariant,
                    exit.x(), exit.y(), exit.z());
            int[] origin = {entryWorld[0] - entryLocal[0], entryWorld[1] + 1 - entryLocal[1],
                    entryWorld[2] - entryLocal[2]};
            int[] exitWorld = {origin[0] + exitLocal[0], origin[1] + exitLocal[1],
                    origin[2] + exitLocal[2]};
            String exitFacing = Transforms.transformFacing(corridorVariant, exit.facing());
            if (!TemplateModel.oppositeFacing(exitFacing)
                    .equals(Transforms.transformFacing(childVariant, childAnchor.facing()))) {
                return null;
            }
            int[] target = {exitWorld[0] + TemplateModel.facingDx(exitFacing),
                    exitWorld[1], exitWorld[2] + TemplateModel.facingDz(exitFacing)};
            Placement.Node child = placeAt(rooms.size(), childMeta, childVariant, childAnchor, target);
            if (child == null || !validRoom(child, parent, false)) {
                return null;
            }
            List<CorridorCell> path = cellsAlongDoor(entryWorld, exitWorld, exitFacing);
            if (terminal) {
                return null;
            }
            List<String> ports = new ArrayList<>();
            for (DoorAnchor spare : corridorMeta.anchors()) {
                if (!spare.id().equals(entry.id()) && !spare.id().equals(exit.id())) {
                    ports.add(spare.id());
                }
            }
            CorridorRun run = new CorridorRun(-1, List.copyOf(path), parentAnchor.width(),
                    parentAnchor.height(), templateId, corridorVariant,
                    new CorridorRun.Entry(entry.x(), entry.y(), entry.z()), List.copyOf(ports));
            if (!validPath(run, parent, child)) {
                return null;
            }
            return new Expansion(parent, parentAnchor, child, childAnchor, run,
                    stairs == 0 ? "corridor" : "staircase", heightDiff, false, weight);
        }

        private Expansion straightExpansion(Placement.Node parent, DoorAnchor parentAnchor,
                TemplateMeta childMeta, Transforms.Variant childVariant, DoorAnchor childAnchor,
                String facing, int[] entryWorld, TemplateMeta corridorMeta,
                Transforms.Variant corridorVariant, DoorAnchor entry, DoorAnchor exit,
                String templateId, int heightDiff, int stairs, double weight) {
            int[] entryLocal = Transforms.transform(corridorMeta, corridorVariant,
                    entry.x(), entry.y(), entry.z());
            int[] exitLocal = Transforms.transform(corridorMeta, corridorVariant,
                    exit.x(), exit.y(), exit.z());
            int[] origin = {entryWorld[0] - entryLocal[0], entryWorld[1] + 1 - entryLocal[1],
                    entryWorld[2] - entryLocal[2]};
            int[] exitWorld = {origin[0] + exitLocal[0], origin[1] + exitLocal[1],
                    origin[2] + exitLocal[2]};
            String exitFacing = Transforms.transformFacing(corridorVariant, exit.facing());
            if (!TemplateModel.oppositeFacing(exitFacing)
                    .equals(Transforms.transformFacing(childVariant, childAnchor.facing()))) {
                return null;
            }
            int[] target = {exitWorld[0] + TemplateModel.facingDx(exitFacing),
                    exitWorld[1], exitWorld[2] + TemplateModel.facingDz(exitFacing)};
            List<CorridorCell> path = cellsAlongDoor(entryWorld, exitWorld, exitFacing);
            if (path == null || path.isEmpty()) {
                return null;
            }
            Placement.Node child = placeAt(rooms.size(), childMeta, childVariant, childAnchor, target);
            CorridorRun run = new CorridorRun(-1, List.copyOf(path), parentAnchor.width(),
                    parentAnchor.height(), templateId, corridorVariant,
                    new CorridorRun.Entry(entry.x(), entry.y(), entry.z()));
            if (child == null || !validRoom(child, parent, false)
                    || !validPath(run, parent, child)) {
                return null;
            }
            return new Expansion(parent, parentAnchor, child, childAnchor, run,
                    stairs == 0 ? "corridor" : "staircase", heightDiff, false, weight);
        }

        private Transforms.Variant corridorVariantFor(String facing) {
            return corridorVariantFor(null, facing);
        }

        private Transforms.Variant corridorVariantFor(TemplateMeta meta, String facing) {
            String tail = TemplateModel.oppositeFacing(facing);
            for (Transforms.Variant variant : new Transforms.Variant[] {
                    new Transforms.Variant(0, false), new Transforms.Variant(90, false),
                    new Transforms.Variant(180, false), new Transforms.Variant(270, false)}) {
                if (meta == null) {
                    if (tail.equals(Transforms.transformFacing(variant, TemplateModel.FACING_E))) {
                        return variant;
                    }
                    continue;
                }
                for (DoorAnchor anchor : meta.anchors()) {
                    if (tail.equals(Transforms.transformFacing(variant, anchor.facing()))) {
                        return variant;
                    }
                }
            }
            return null;
        }

        private List<DoorAnchor> entryAnchorsOf(TemplateMeta meta, Transforms.Variant variant, String facing) {
            String tail = TemplateModel.oppositeFacing(facing);
            List<DoorAnchor> result = new ArrayList<>();
            for (DoorAnchor anchor : meta.anchors()) {
                if (tail.equals(Transforms.transformFacing(variant, anchor.facing()))) {
                    result.add(anchor);
                }
            }
            return result;
        }

        private List<DoorAnchor> exitAnchorsOf(TemplateMeta meta, Transforms.Variant variant,
                String facing, DoorAnchor entry) {
            List<DoorAnchor> result = new ArrayList<>();
            for (DoorAnchor anchor : meta.anchors()) {
                if (anchor.id().equals(entry.id())) {
                    continue;
                }
                result.add(anchor);
            }
            return result;
        }

        private List<CorridorCell> cellsAlongDoor(int[] entry, int[] exit, String exitFacing) {
            int entryFloorY = entry[1];
            int exitFloorY = exit[1] - 1;
            int dx = exit[0] - entry[0];
            int dz = exit[2] - entry[2];
            int rise = exitFloorY - entryFloorY;
            List<CorridorCell> path = new ArrayList<>();
            int x = entry[0];
            int z = entry[2];
            int total = Math.abs(dx) + Math.abs(dz);
            int stepX = Integer.signum(dx);
            int stepZ = Integer.signum(dz);
            int done = 0;
            int y = entryFloorY;
            path.add(new CorridorCell(x, y, z, true));
            for (int i = 0; i < Math.abs(dx); i++) {
                if (checkWork()) {
                    return List.of();
                }
                x += stepX;
                done++;
                y = total == 0 ? exitFloorY
                        : entryFloorY + (int) Math.round((double) rise * done / total);
                path.add(new CorridorCell(x, y, z, true));
            }
            for (int i = 0; i < Math.abs(dz); i++) {
                if (checkWork()) {
                    return List.of();
                }
                z += stepZ;
                done++;
                y = total == 0 ? exitFloorY
                        : entryFloorY + (int) Math.round((double) rise * done / total);
                path.add(new CorridorCell(x, y, z, true));
            }
            return path;
        }

        private List<Expansion> portExpansions(CorridorRun run, TemplateMeta corridorMeta, DoorAnchor port) {
            if (++evaluations > config.spatial.maxSearchStates() * 4) {
                failure = "search-exhausted";
                terminal = true;
                return List.of();
            }
            List<Expansion> result = new ArrayList<>();
            Placement.Node view = portView(run, corridorMeta, port);
            String facing = view.anchorFacing(port);
            if (TemplateModel.isVertical(facing)) {
                if (trace != null) { trace.onPrune(view.nodeId(), port.id(), "port-vertical"); }
                return result;
            }
            int[] from = view.anchorWorld(port);
            DoorCompatibility type = DoorCompatibility.from(port);
            if (usedDoorsOf(portNodeKey(run.edgeIndex())) + 1 > maxDoorsFor(corridorMeta)) {
                if (trace != null) { trace.onPrune(view.nodeId(), port.id(), "port-max-doors"); }
                return result;
            }
            if (targetRooms - roomCount() > 0) {
                int[] target = {from[0] + TemplateModel.facingDx(facing), from[1],
                        from[2] + TemplateModel.facingDz(facing)};
                for (Assigner.TemplateOption option : options) {
                    if (checkWork()) {
                        return List.of();
                    }
                    if (option.maxCount() > 0 && counts.getOrDefault(option.typeId(), 0) >= option.maxCount()) {
                        continue;
                    }
                    TemplateMeta childMeta = metas.get(option.typeId());
                    if (childMeta == null || childMeta.mask() == null) {
                        continue;
                    }
                    List<DoorAnchor> doors = compatibleDoors(childMeta, type);
                    if (doors.isEmpty()) {
                        continue;
                    }
                    for (Transforms.Variant variant : variants(childMeta)) {
                        for (DoorAnchor childAnchor : doors) {
                            if (checkWork()) {
                                return List.of();
                            }
                            if (TemplateModel.isVertical(childAnchor.facing())
                                    || !TemplateModel.oppositeFacing(facing)
                                    .equals(Transforms.transformFacing(variant, childAnchor.facing()))) {
                                continue;
                            }
                            Placement.Node child = placeAt(rooms.size(), childMeta, variant, childAnchor, target);
                            if (child == null || !validRoom(child, null, true)) {
                                continue;
                            }
                            result.add(new Expansion(view, port, child, childAnchor, null, "direct", 0, false,
                                    expansionWeight(option.weight(), false), true, run.edgeIndex()));
                        }
                    }
                }
            }
            if (!terminal && config.spatial.loopChance() > 0) {
                portLoops(result, run, view, port, from, facing, type);
            }
            return result;
        }

        private void portLoops(List<Expansion> result, CorridorRun run, Placement.Node view, DoorAnchor port,
                int[] from, String facing, DoorCompatibility type) {
            if (!config.corridor.directAllowed()) {
                return;
            }
            for (RoomPlacement other : rooms) {
                if (checkWork()) {
                    return;
                }
                if (usedDoorsOf(other.nodeId()) + 1 > maxDoorsFor(other.meta())) {
                    continue;
                }
                for (DoorAnchor otherAnchor : compatibleDoors(other.meta(), type)) {
                    if (checkWork()) {
                        return;
                    }
                    if (usedPorts.contains(roomPortKey(other.nodeId(), otherAnchor.id()))) {
                        continue;
                    }
                    int[] to = other.anchorWorld(otherAnchor);
                    if (!TemplateModel.oppositeFacing(facing).equals(other.anchorFacing(otherAnchor))
                            || from[0] + TemplateModel.facingDx(facing) != to[0]
                            || from[1] != to[1]
                            || from[2] + TemplateModel.facingDz(facing) != to[2]) {
                        continue;
                    }
                    result.add(new Expansion(view, port, other, otherAnchor, null, "direct", 0, true,
                            config.spatial.loopChance(), true, run.edgeIndex()));
                }
            }
        }

        private record CorridorPortView(int nodeId, String typeId, TemplateMeta meta,
                Transforms.Variant variant, int originX, int originY, int originZ)
                implements Placement.Node {

            @Override
            public boolean isRoom() {
                return false;
            }
        }

        private void addLoops(List<Expansion> result, Placement.Node parent, DoorAnchor parentAnchor,
                int[] from, String facing, DoorCompatibility type) {
            for (RoomPlacement other : rooms) {
                if (checkWork()) {
                    return;
                }
                if (other.nodeId() == parent.nodeId() || linkedPairs.contains(pairKey(parent.nodeId(), other.nodeId()))) {
                    continue;
                }
                if (usedDoorsOf(parent.nodeId()) + 1 > maxDoorsFor(parent.meta())
                        || usedDoorsOf(other.nodeId()) + 1 > maxDoorsFor(other.meta())) {
                    continue;
                }
                for (DoorAnchor otherAnchor : compatibleDoors(other.meta(), type)) {
                    if (checkWork()) {
                        return;
                    }
                    if (usedPorts.contains(roomPortKey(other.nodeId(), otherAnchor.id()))) {
                        continue;
                    }
                    int[] to = other.anchorWorld(otherAnchor);
                    String otherFacing = other.anchorFacing(otherAnchor);
                    if (!TemplateModel.oppositeFacing(facing).equals(otherFacing)) {
                        continue;
                    }
                    if (TemplateModel.isVertical(facing)) {
                        int delta = to[1] - from[1];
                        if (to[0] == from[0] && to[2] == from[2]
                                && delta != 0 && Integer.signum(delta) == TemplateModel.facingDy(facing)
                                && config.spatial.templateConnections()) {
                            result.add(new Expansion(parent, parentAnchor, other, otherAnchor, null,
                                    "template", delta, true, config.spatial.loopChance()));
                        }
                        continue;
                    }
                    if (config.corridor.directAllowed()
                            && from[0] + TemplateModel.facingDx(facing) == to[0]
                            && from[2] + TemplateModel.facingDz(facing) == to[2]
                            && from[1] == to[1]) {
                        result.add(new Expansion(parent, parentAnchor, other, otherAnchor, null,
                                "direct", 0, true, config.spatial.loopChance()));
                    }
                    if (corridorAllowed(parentAnchor)) {
                        CorridorRun path = fixedCorridor(from, facing, to, parent, other,
                                parentAnchor);
                        if (path != null) {
                            result.add(new Expansion(parent, parentAnchor, other, otherAnchor, path,
                                    "corridor", to[1] - from[1], true,
                                    config.spatial.loopChance()));
                        }
                    }
                }
            }
        }

        private CorridorRun fixedCorridor(int[] from, String fromFacing, int[] to,
                Placement.Node parent, Placement.Node other, DoorAnchor parentAnchor) {
            if (Math.abs(from[1] - to[1]) > config.corridor.maxHeightDiff()) {
                return null;
            }
            Transforms.Variant variant = corridorVariantFor(fromFacing);
            if (variant == null) {
                return null;
            }
            int[] entryWorld = {from[0] + TemplateModel.facingDx(fromFacing), from[1] - 1,
                    from[2] + TemplateModel.facingDz(fromFacing)};
            for (Assigner.TemplateOption option : corridorOptions) {
                if (checkWork()) {
                    return null;
                }
                CorridorRun run = straightRun(option.typeId(), metas.get(option.typeId()), variant,
                        fromFacing, entryWorld, to, parentAnchor);
                if (run != null && validPath(run, parent, other)) {
                    return run;
                }
            }
            return null;
        }

        private CorridorRun straightRun(String templateId, TemplateMeta meta, Transforms.Variant variant,
                String entryFacing, int[] entryWorld, int[] to, DoorAnchor parentAnchor) {
            if (meta == null) {
                return null;
            }
            for (DoorAnchor entry : entryAnchorsOf(meta, variant, entryFacing)) {
                for (DoorAnchor exit : exitAnchorsOf(meta, variant, entryFacing, entry)) {
                    if (checkWork()) {
                        return null;
                    }
                    CorridorRun run = runForDoors(templateId, meta, variant, entry, exit,
                            entryWorld, parentAnchor);
                    if (run != null) {
                        int[] exitDoorWorld = exitDoorWorldOf(meta, variant, entry, exit, entryWorld);
                        if (exitDoorWorld == null) {
                            continue;
                        }
                        if (exitDoorWorld[0] != to[0] || exitDoorWorld[1] != to[1]
                                || exitDoorWorld[2] != to[2]) {
                            continue;
                        }
                        return run;
                    }
                }
            }
            return null;
        }

        private CorridorRun runForDoors(String templateId, TemplateMeta meta, Transforms.Variant variant,
                DoorAnchor entry, DoorAnchor exit, int[] entryWorld, DoorAnchor parentAnchor) {
            int[] exitDoorWorld = exitDoorWorldOf(meta, variant, entry, exit, entryWorld);
            if (exitDoorWorld == null) {
                return null;
            }
            String exitFacing = Transforms.transformFacing(variant, exit.facing());
            List<CorridorCell> path = cellsAlongDoor(entryWorld, exitDoorWorld, exitFacing);
            if (path == null || path.isEmpty()) {
                return null;
            }
            return new CorridorRun(-1, List.copyOf(path), parentAnchor.width(),
                    parentAnchor.height(), templateId, variant,
                    new CorridorRun.Entry(entry.x(), entry.y(), entry.z()));
        }

        private int[] exitDoorWorldOf(TemplateMeta meta, Transforms.Variant variant,
                DoorAnchor entry, DoorAnchor exit, int[] entryWorld) {
            int[] entryLocal = Transforms.transform(meta, variant, entry.x(), entry.y(), entry.z());
            int[] exitLocal = Transforms.transform(meta, variant, exit.x(), exit.y(), exit.z());
            int[] origin = {entryWorld[0] - entryLocal[0], entryWorld[1] + 1 - entryLocal[1],
                    entryWorld[2] - entryLocal[2]};
            return new int[] {origin[0] + exitLocal[0], origin[1] + exitLocal[1],
                    origin[2] + exitLocal[2]};
        }

        private Undo apply(Expansion expansion) {
            String firstPort = expansion.parentIsPort()
                    ? corridorPortKey(expansion.portEdgeIndex(), expansion.parentAnchor().id())
                    : roomPortKey(expansion.parent().nodeId(), expansion.parentAnchor().id());
            String secondPort = roomPortKey(expansion.child().nodeId(), expansion.childAnchor().id());
            boolean addedFirstPort = markPort(firstPort, expansion.parent().nodeId());
            boolean addedSecondPort = markPort(secondPort, expansion.child().nodeId());
            int oldCount = counts.getOrDefault(expansion.child().typeId(), 0);
            if (!expansion.loop()) {
                registerNode(expansion.child());
                if (expansion.child().isRoom()) {
                    counts.put(expansion.child().typeId(), oldCount + 1);
                }
            }
            LinkRecord link = new LinkRecord(links.size(), expansion.parent().nodeId(),
                    expansion.child().nodeId(), expansion.parentAnchor().id(), expansion.childAnchor().id(),
                    expansion.form(), expansion.heightDiff());
            if (expansion.parentIsPort()) {
                link = link.withPortParent(expansion.portEdgeIndex());
            }
            links.add(link);
            linkedPairs.add(pairKey(link.parentNodeId(), link.childNodeId()));
            CorridorRun corridor = expansion.corridor();
            if (corridor != null) {
                corridor = new CorridorRun(corridors.size(), corridor.cells(),
                        corridor.sectionWidth(), corridor.sectionHeight(), corridor.templateId(),
                        corridor.variant(), corridor.entry(), corridor.ports());
                corridors.add(corridor);
            }
            List<String> oldPorts = List.of();
            if (expansion.parentIsPort()) {
                int edge = expansion.portEdgeIndex();
                CorridorRun owner = corridorAt(edge);
                oldPorts = owner.ports();
                replaceCorridor(edge, owner.withPorts(minus(owner.ports(), expansion.parentAnchor().id())));
            }
            List<Long> roomCells = expansion.loop() ? List.of() : occupy(expansion.child());
            List<Long> pathCells = corridor == null ? List.of()
                    : occupyPath(corridor, corridor.sectionHeight());
            if (trace != null) {
                trace.onApply(expansion.parent().nodeId(), expansion.parentAnchor().id(),
                        expansion.child().nodeId(), expansion.child().typeId(), expansion.form());
            }
            return new Undo(expansion.loop() ? null : expansion.child(), link, corridor,
                    firstPort, secondPort, addedFirstPort, addedSecondPort,
                    expansion.child().typeId(), oldCount, roomCells, pathCells,
                    expansion.parentIsPort() ? expansion.portEdgeIndex() : -1, oldPorts);
        }

        private CorridorRun corridorAt(int edgeIndex) {
            for (CorridorRun run : corridors) {
                if (run.edgeIndex() == edgeIndex) {
                    return run;
                }
            }
            throw new IllegalStateException("走廊不存在: " + edgeIndex);
        }

        private void replaceCorridor(int edgeIndex, CorridorRun replacement) {
            for (int i = 0; i < corridors.size(); i++) {
                if (corridors.get(i).edgeIndex() == edgeIndex) {
                    corridors.set(i, replacement);
                    return;
                }
            }
        }

        private static List<String> minus(List<String> source, String remove) {
            List<String> result = new ArrayList<>(source.size());
            for (String item : source) {
                if (!item.equals(remove)) {
                    result.add(item);
                }
            }
            return List.copyOf(result);
        }

        private void registerNode(Placement.Node node) {
            RoomPlacement room = (RoomPlacement) node;
            rooms.add(room);
            byId.put(room.nodeId(), room);
        }

        private void unregisterNode(Placement.Node node) {
            if (node == null) {
                return;
            }
            RoomPlacement room = (RoomPlacement) node;
            rooms.remove(room);
            byId.remove(room.nodeId());
        }

        private void undo(Undo change) {
            if (trace != null && change.addedNode() != null) {
                trace.onUndo(change.addedNode().nodeId(), "backtrack");
            }
            if (change.corridor() != null) {
                corridors.remove(change.corridor());
                for (Long cell : change.corridorCells()) {
                    corridorCells.remove(cell);
                }
            }
            links.remove(change.link());
            linkedPairs.remove(pairKey(change.link().parentNodeId(), change.link().childNodeId()));
            if (change.addedFirstPort()) {
                releasePort(change.firstPort(), change.link().parentNodeId());
            }
            if (change.addedSecondPort()) {
                releasePort(change.secondPort(), change.link().childNodeId());
            }
            if (change.addedNode() != null) {
                unregisterNode(change.addedNode());
                for (Long cell : change.roomCells()) {
                    occupied.remove(cell);
                }
                counts.put(change.typeId(), change.oldCount());
            }
            if (change.portEdgeIndex() >= 0) {
                replaceCorridor(change.portEdgeIndex(), corridorAt(change.portEdgeIndex())
                        .withPorts(change.oldPorts()));
            }
        }

        private List<Long> occupy(Placement.Node room) {
            List<Long> added = new ArrayList<>();
            roomCells(room, packed -> {
                if (occupied.putIfAbsent(packed, room.nodeId()) == null) {
                    added.add(packed);
                }
                return true;
            });
            return added;
        }

        private boolean roomCells(Placement.Node room, LongPredicate test) {
            return room.meta().mask().allCellsMatch(entry -> {
                if (checkWork()) {
                    return false;
                }
                int[] local = Transforms.transform(room.meta(), room.variant(),
                        TemplateModel.unpackX(entry), TemplateModel.unpackY(entry), TemplateModel.unpackZ(entry));
                return test.test(TemplateModel.packCell(room.originX() + local[0], room.originY() + local[1],
                        room.originZ() + local[2]));
            });
        }

        private List<Long> occupyPath(CorridorRun run, int sectionHeight) {
            List<Long> added = new ArrayList<>();
            corridorFootprint(run, sectionHeight, cell -> {
                long packed = TemplateModel.packCell(cell[0], cell[1], cell[2]);
                if (corridorCells.add(packed)) {
                    added.add(packed);
                }
                return true;
            });
            return added;
        }

        private boolean corridorFootprint(CorridorRun run, int sectionHeight, Predicate<int[]> test) {
            TemplateMeta meta = run.templateId() == null ? null : metas.get(run.templateId());
            Mask mask = meta == null ? null : meta.mask();
            if (mask != null && !mask.isEmpty()) {
                int[] origin = CorridorAssembler.placementOf(run, meta);
                if (origin != null) {
                    Transforms.Variant variant = run.variant() == null ? new Transforms.Variant(0, false) : run.variant();
                    return mask.allCellsMatch(entry -> {
                        if (checkWork()) {
                            return false;
                        }
                        int[] cell = Transforms.transform(meta, variant,
                                TemplateModel.unpackX(entry), TemplateModel.unpackY(entry), TemplateModel.unpackZ(entry));
                        cell[0] += origin[0];
                        cell[1] += origin[1];
                        cell[2] += origin[2];
                        return test.test(cell);
                    });
                }
            }
            for (CorridorCell cell : run.cells()) {
                for (int y = 0; y <= sectionHeight; y++) {
                    if (checkWork() || !test.test(new int[] {cell.x(), cell.y() + y, cell.z()})) {
                        return false;
                    }
                }
            }
            return true;
        }

        private boolean validRoom(Placement.Node candidate, Placement.Node parent, boolean direct) {
            if (candidate.meta().mask() == null || outOfBounds(candidate)) {
                return false;
            }
            boolean corridor = !candidate.isRoom();
            for (RoomPlacement existing : rooms) {
                if (checkWork()) {
                    return false;
                }
                if (direct && parent != null && existing.nodeId() == parent.nodeId()) {
                    continue;
                }
                if (direct && sharesBoundary(candidate, existing)) {
                    continue;
                }
                if (!corridor && separatedBoxConflict(candidate, existing)) {
                    return false;
                }
                if (corridor && separatedBoxVerticalConflict(candidate, existing)) {
                    return false;
                }
            }
            return roomCells(candidate, packed -> !occupied.containsKey(packed) && !corridorCells.contains(packed));
        }

        private boolean sharesBoundary(Placement.Node a, Placement.Node b) {
            int aMaxX = a.originX() + Transforms.footprintX(a.meta(), a.variant()) - 1;
            int aMaxZ = a.originZ() + Transforms.footprintZ(a.meta(), a.variant()) - 1;
            int bMaxX = b.originX() + Transforms.footprintX(b.meta(), b.variant()) - 1;
            int bMaxZ = b.originZ() + Transforms.footprintZ(b.meta(), b.variant()) - 1;
            boolean xTouch = aMaxX + 1 == b.originX() || bMaxX + 1 == a.originX();
            boolean zTouch = aMaxZ + 1 == b.originZ() || bMaxZ + 1 == a.originZ();
            boolean yOverlap = a.originY() + a.meta().sizeY() - 1 >= b.originY()
                    && a.originY() <= b.originY() + b.meta().sizeY() - 1;
            boolean xOverlap = a.originX() <= bMaxX && aMaxX >= b.originX();
            boolean zOverlap = a.originZ() <= bMaxZ && aMaxZ >= b.originZ();
            boolean yTouch = a.originY() + a.meta().sizeY() == b.originY()
                    || b.originY() + b.meta().sizeY() == a.originY();
            return (xTouch && yOverlap && zOverlap) || (zTouch && yOverlap && xOverlap)
                    || (yTouch && xOverlap && zOverlap);
        }

        private boolean separatedBoxVerticalConflict(Placement.Node a, Placement.Node b) {
            int marginY = config.spatial.verticalMargin();
            int aMaxY = a.originY() + a.meta().sizeY() - 1;
            int bMaxY = b.originY() + b.meta().sizeY() - 1;
            int aMaxX = a.originX() + Transforms.footprintX(a.meta(), a.variant()) - 1;
            int aMaxZ = a.originZ() + Transforms.footprintZ(a.meta(), a.variant()) - 1;
            int bMaxX = b.originX() + Transforms.footprintX(b.meta(), b.variant()) - 1;
            int bMaxZ = b.originZ() + Transforms.footprintZ(b.meta(), b.variant()) - 1;
            boolean xOverlap = a.originX() <= bMaxX && aMaxX >= b.originX();
            boolean zOverlap = a.originZ() <= bMaxZ && aMaxZ >= b.originZ();
            return xOverlap && zOverlap
                    && a.originY() - marginY <= bMaxY && aMaxY + marginY >= b.originY();
        }

        private boolean separatedBoxConflict(Placement.Node a, Placement.Node b) {
            int marginX = config.spatial.horizontalMargin();
            int marginY = config.spatial.verticalMargin();
            int aMaxX = a.originX() + Transforms.footprintX(a.meta(), a.variant()) - 1;
            int aMaxY = a.originY() + a.meta().sizeY() - 1;
            int aMaxZ = a.originZ() + Transforms.footprintZ(a.meta(), a.variant()) - 1;
            int bMaxX = b.originX() + Transforms.footprintX(b.meta(), b.variant()) - 1;
            int bMaxY = b.originY() + b.meta().sizeY() - 1;
            int bMaxZ = b.originZ() + Transforms.footprintZ(b.meta(), b.variant()) - 1;
            return a.originX() - marginX <= bMaxX && aMaxX + marginX >= b.originX()
                    && a.originY() - marginY <= bMaxY && aMaxY + marginY >= b.originY()
                    && a.originZ() - marginX <= bMaxZ && aMaxZ + marginX >= b.originZ();
        }

        private boolean validPath(CorridorRun run, Placement.Node parent, Placement.Node child) {
            Set<Long> seen = new HashSet<>();
            return corridorFootprint(run, run.sectionHeight(), cell -> {
                long packed = TemplateModel.packCell(cell[0], cell[1], cell[2]);
                if (!seen.add(packed) || corridorCells.contains(packed)) {
                    return false;
                }
                Integer owner = occupied.get(packed);
                if (owner != null && owner != parent.nodeId() && owner != child.nodeId()) {
                    return false;
                }
                if (maskAt(parent, cell[0], cell[1], cell[2])) {
                    return false;
                }
                return !child.isRoom() || !maskAt(child, cell[0], cell[1], cell[2]);
            });
        }

        private boolean maskAt(Placement.Node room, int x, int y, int z) {
            int[] local = Transforms.transformInverse(room.meta(), room.variant(),
                    x - room.originX(), y - room.originY(), z - room.originZ());
            return room.meta().mask().has(local[0], local[1], local[2]);
        }

        private boolean validFinal() {
            if (roomCount() != targetRooms || !mandatoryValid()) {
                failure = "mandatory-capacity";
                return false;
            }
            for (Placement.Node node : allNodes()) {
                for (DoorAnchor anchor : node.meta().anchors()) {
                    if (!usedPorts.contains(roomPortKey(node.nodeId(), anchor.id()))
                            && TemplateModel.POLICY_REJECT.equals(anchor.policyOrDefault(node.meta().doorPolicy()))) {
                        failure = "door-reject";
                        return false;
                    }
                }
            }
            for (CorridorRun run : corridors) {
                TemplateMeta meta = run.templateId() == null ? null : metas.get(run.templateId());
                for (String portId : run.ports()) {
                    DoorAnchor anchor = meta == null ? null : meta.anchor(portId);
                    if (anchor != null && TemplateModel.POLICY_REJECT
                            .equals(anchor.policyOrDefault(meta.doorPolicy()))) {
                        failure = "door-reject";
                        return false;
                    }
                }
            }
            return true;
        }

        private Layout finish() {
            List<UnconnectedAnchor> open = new ArrayList<>();
            for (Placement.Node node : allNodes()) {
                for (DoorAnchor anchor : node.meta().anchors()) {
                    if (usedPorts.contains(roomPortKey(node.nodeId(), anchor.id()))) {
                        continue;
                    }
                    open.add(new UnconnectedAnchor(node.nodeId(), node.typeId(), anchor.id(),
                            anchor.policyOrDefault(node.meta().doorPolicy()), node.anchorWorld(anchor),
                            node.anchorFacing(anchor), anchor.width(), anchor.height(), anchor.connectionKind()));
                }
            }
            for (CorridorRun run : corridors) {
                if (run.ports().isEmpty()) {
                    continue;
                }
                TemplateMeta meta = run.templateId() == null ? null : metas.get(run.templateId());
                if (meta == null) {
                    continue;
                }
                for (String portId : run.ports()) {
                    DoorAnchor anchor = meta.anchor(portId);
                    if (anchor == null) {
                        continue;
                    }
                    Placement.Node view = portView(run, meta, anchor);
                    open.add(new UnconnectedAnchor(view.nodeId(), run.templateId(), anchor.id(),
                            anchor.policyOrDefault(meta.doorPolicy()), view.anchorWorld(anchor),
                            view.anchorFacing(anchor), anchor.width(), anchor.height(), anchor.connectionKind()));
                }
            }
            return new Layout(List.copyOf(rooms), List.copyOf(corridors), List.copyOf(links),
                    List.copyOf(open), searchStates);
        }

        private boolean mandatoryValid() {
            for (Assigner.TemplateOption option : options) {
                if (!isRoom(option.typeId())) {
                    continue;
                }
                int count = counts.getOrDefault(option.typeId(), 0);
                if (count < option.minCount() || option.maxCount() > 0 && count > option.maxCount()) {
                    return false;
                }
            }
            Map<Integer, Integer> depths = depths();
            int deepest = rooms.stream().mapToInt(room -> depths.getOrDefault(room.nodeId(), 0)).max().orElse(0);
            for (Assigner.MandatoryRule rule : rules) {
                int count = mandatoryCount(rule);
                if (count < Math.max(1, rule.minCount()) || rule.maxCount() > 0 && count > rule.maxCount()) {
                    return false;
                }
                if (count == 0) {
                    continue;
                }
                if ("root".equals(rule.placementRule())) {
                    RoomPlacement root = byId.get(0);
                    if (root == null || !metas.get(root.typeId()).tags().contains(rule.tag())) {
                        return false;
                    }
                } else if ("deepest".equals(rule.placementRule())) {
                    boolean found = false;
                    for (RoomPlacement room : rooms) {
                        if (isRoom(room.typeId()) && depths.getOrDefault(room.nodeId(), 0) == deepest
                                && room.meta().tags().contains(rule.tag())) {
                            found = true;
                            break;
                        }
                    }
                    if (!found) {
                        return false;
                    }
                } else if ("branch-percentile".equals(rule.placementRule())) {
                    int min = targetRooms * rule.percentile() / 100;
                    int max = Math.min(targetRooms, targetRooms * (rule.percentile() + 20) / 100);
                    boolean found = false;
                    for (RoomPlacement room : rooms) {
                        int depth = depths.getOrDefault(room.nodeId(), 0);
                        if (isRoom(room.typeId()) && depth >= min && depth <= max
                                && room.meta().tags().contains(rule.tag())) {
                            found = true;
                            break;
                        }
                    }
                    if (!found) {
                        return false;
                    }
                }
            }
            return true;
        }

        private int mandatoryCount(Assigner.MandatoryRule rule) {
            int count = 0;
            for (RoomPlacement room : rooms) {
                if (isRoom(room.typeId()) && room.meta().tags().contains(rule.tag())) {
                    count++;
                }
            }
            return count;
        }

        private Map<Integer, Integer> depths() {
            Map<Integer, List<Integer>> adjacency = new HashMap<>();
            for (LinkRecord link : links) {
                adjacency.computeIfAbsent(link.parentNodeId(), key -> new ArrayList<>()).add(link.childNodeId());
                adjacency.computeIfAbsent(link.childNodeId(), key -> new ArrayList<>()).add(link.parentNodeId());
            }
            Map<Integer, Integer> result = new HashMap<>();
            ArrayDeque<Integer> queue = new ArrayDeque<>();
            result.put(0, 0);
            queue.add(0);
            while (!queue.isEmpty()) {
                int current = queue.poll();
                for (int next : adjacency.getOrDefault(current, List.of())) {
                    if (!result.containsKey(next)) {
                        result.put(next, result.get(current) + 1);
                        queue.add(next);
                    }
                }
            }
            return result;
        }

        private int roomCount() {
            int count = 0;
            for (RoomPlacement room : rooms) {
                if (isRoom(room.typeId())) {
                    count++;
                }
            }
            return count;
        }

        private int nodeCapacity() {
            return targetRooms * 3 + 2;
        }

        private boolean nodesExceeded() {
            return rooms.size() >= nodeCapacity();
        }

        private List<Placement.Node> allNodes() {
            return new ArrayList<>(rooms);
        }

        private Placement.Node nodeOf(int nodeId) {
            return byId.get(nodeId);
        }

        private boolean hasVerticalDeclaration(DoorAnchor first, DoorAnchor second) {
            return first.verticalDelta() != null && first.verticalDelta() != 0
                    || second.verticalDelta() != null && second.verticalDelta() != 0;
        }

        private int maxDoorsFor(TemplateMeta meta) {
            Integer perTemplate = config.multiDoors.get(meta.id());
            return perTemplate != null ? perTemplate : config.corridor.maxDoorsPerStructure();
        }

        private boolean markPort(String port, int nodeId) {
            if (!usedPorts.add(port)) {
                return false;
            }
            usedDoorCounts.merge(nodeId, 1, Integer::sum);
            return true;
        }

        private void releasePort(String port, int nodeId) {
            usedPorts.remove(port);
            usedDoorCounts.computeIfPresent(nodeId, (key, count) -> count == 1 ? null : count - 1);
        }

        private int usedDoorsOf(int nodeId) {
            return usedDoorCounts.getOrDefault(nodeId, 0);
        }

        private String roomPortKey(int nodeId, String anchorId) {
            return nodeId + ":" + anchorId;
        }

        private String corridorPortKey(int edgeIndex, String anchorId) {
            return "corridor:" + edgeIndex + ":" + anchorId;
        }

        private boolean isRoom(String id) {
            TemplateMeta meta = metas.get(id);
            return meta != null && TemplateModel.TYPE_ROOM.equals(meta.structureType());
        }

        private List<Transforms.Variant> variants(TemplateMeta meta) {
            List<Transforms.Variant> result = new ArrayList<>();
            int[] rotations = config.orientation.rotatable() && meta.rotatable()
                    ? new int[] {0, 90, 180, 270} : new int[] {0};
            for (int rotation : rotations) {
                result.add(new Transforms.Variant(rotation, false));
                if (config.orientation.mirrorAxis().equals("x") && meta.mirrorable()) {
                    result.add(new Transforms.Variant(rotation, true));
                }
            }
            return result;
        }

        private Placement.Node placeAt(int nodeId, TemplateMeta meta, Transforms.Variant variant,
                DoorAnchor anchor, int[] target) {
            int[] local = Transforms.transform(meta, variant, anchor.x(), anchor.y(), anchor.z());
            return new RoomPlacement(nodeId, meta.id(), meta, variant,
                    target[0] - local[0], target[1] - local[1], target[2] - local[2]);
        }

        private int chooseHeight(DoorAnchor parent, DoorAnchor child) {
            Integer explicit = parent.verticalDelta() != null ? parent.verticalDelta() : child.verticalDelta();
            return explicit != null ? explicit : 0;
        }

        private boolean corridorAllowed(DoorAnchor anchor) {
            if (anchor == null || anchor.width() < 1 || anchor.height() < 1) {
                return false;
            }
            if (!config.corridor.corridorEnabled()) {
                return false;
            }
            if (config.spatial.proceduralConnections()) {
                return true;
            }
            for (TemplateMeta meta : metas.values()) {
                if (TemplateModel.TYPE_CORRIDOR.equals(meta.structureType())) {
                    return true;
                }
            }
            return false;
        }

        private double expansionWeight(int weight, boolean vertical) {
            double base = Math.max(1, weight);
            if (vertical) {
                base *= Math.max(0.01D, config.spatial.verticalChance() / 50.0D);
            }
            return base;
        }

        private Port consider(Port best, Placement.Node node, DoorAnchor anchor, List<Expansion> candidates) {
            boolean better = best == null || candidates.size() < best.expansions().size();
            double[] rolls = better ? new double[candidates.size()] : null;
            for (int i = 0; i < candidates.size(); i++) {
                if (checkWork()) {
                    return null;
                }
                double roll = random.nextDouble();
                if (better) {
                    rolls[i] = roll;
                }
            }
            return better ? new Port(node, anchor, candidates, rolls) : best;
        }

        private List<Expansion> ranked(Port port) {
            List<Expansion> source = port.expansions();
            if (source.size() < 2) {
                return source;
            }
            Map<Expansion, Double> scores = new HashMap<>();
            for (int i = 0; i < source.size(); i++) {
                if (checkWork()) {
                    return List.of();
                }
                Expansion expansion = source.get(i);
                double weight = Math.max(0.0001D, expansion.weight());
                scores.put(expansion, -Math.log(Math.max(Double.MIN_VALUE, port.rolls()[i])) / weight);
            }
            Map<Integer, List<Ranked>> buckets = new TreeMap<>();
            for (Expansion expansion : source) {
                if (checkWork()) {
                    return List.of();
                }
                buckets.computeIfAbsent(priorityOf(expansion.child().typeId()), key -> new ArrayList<>())
                        .add(new Ranked(expansion, scores.get(expansion)));
            }
            List<Expansion> result = new ArrayList<>(source.size());
            for (List<Ranked> bucket : buckets.values()) {
                if (stopped()) {
                    return List.of();
                }
                bucket.sort(Comparator.comparingDouble(Ranked::score));
                for (Ranked ranked : bucket) {
                    result.add(ranked.expansion());
                }
            }
            return result;
        }

        private List<RoomPlacement> shuffledRoots(List<RoomPlacement> source) {
            List<RoomPlacement> result = new ArrayList<>(source);
            Collections.shuffle(result, random);
            return result;
        }

        private boolean outOfBounds(Placement.Node room) {
            return Math.abs(room.originX()) > 1_000_000 || Math.abs(room.originZ()) > 1_000_000
                    || room.originY() < -1_000_000 || room.originY() > 1_000_000;
        }

        private String pairKey(int a, int b) {
            return Math.min(a, b) + ":" + Math.max(a, b);
        }

        private int valueOrZero(Integer first, Integer second) {
            return first != null ? first : second == null ? 0 : second;
        }
    }
}
