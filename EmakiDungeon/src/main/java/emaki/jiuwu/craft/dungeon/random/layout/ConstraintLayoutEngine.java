package emaki.jiuwu.craft.dungeon.random.layout;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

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

    /**
     * 布局搜索的逐步追踪钩子, 供 debug 模块输出"哪一步、触发什么、做了什么"。
     *
     * <p>实现方必须自己保证线程安全 (搜索在异步线程内执行)。不追踪时传 null 即可。
     */
    public interface Trace {
        /** 搜索启动: 种子、目标房量、可用模板数。 */
        default void onStart(long seed, int targetRooms, int templateCount) {
        }

        /** 选门: 哪个节点的哪扇门被选中, 该门有几个候选。 */
        default void onChoosePort(int nodeId, String typeId, String anchorId, int candidates) {
        }

        /** 应用一条扩展: 父门 -> 子节点, 形态 (direct/corridor/staircase/template)。 */
        default void onApply(int parentNodeId, String parentAnchor, int childNodeId, String childType,
                String form) {
        }

        /** 回滚一条扩展。 */
        default void onUndo(int childNodeId, String reason) {
        }

        /** 搜索结束: 是否成功、失败原因、消耗的搜索状态数。 */
        default void onFinish(boolean success, String failure, int searchStates) {
        }

        /** 候选被剪掉: 哪个节点哪扇门、被什么规则剪掉。 */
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
        Search search = new Search(seed, Math.max(1, roomCount), metas, options, rules, config, limits, baseY, trace);
        return search.run();
    }

    private record Expansion(Placement.Node parent, DoorAnchor parentAnchor,
            Placement.Node child, DoorAnchor childAnchor, CorridorRun corridor,
            String form, int heightDiff, boolean loop, double weight) {
    }

    private record Port(Placement.Node node, DoorAnchor anchor, List<Expansion> expansions) {
    }

    private record Undo(Placement.Node addedNode, LinkRecord link, CorridorRun corridor,
            String firstPort, String secondPort, boolean addedFirstPort, boolean addedSecondPort,
            String typeId, int oldCount,
            List<Long> roomCells, List<Long> corridorCells) {
    }

    private static final class Search {
        private final Random random;
        private final int targetRooms;
        private final Map<String, TemplateMeta> metas;
        private final List<Assigner.TemplateOption> options;
        private final List<Assigner.MandatoryRule> rules;
        private final RandomConfig config;
        private final RandomConfig.Limits limits;
        private final int baseY;
        private final List<RoomPlacement> rooms = new ArrayList<>();
        private final Map<Integer, RoomPlacement> byId = new LinkedHashMap<>();
        /** 走廊节点: 与房间同构的可展开节点, 让走廊剩余的门也能被选中延伸。 */
        private final List<Placement.CorridorPlacement> corridorNodes = new ArrayList<>();
        private final Map<Integer, Placement.CorridorPlacement> corridorById = new LinkedHashMap<>();
        private final List<LinkRecord> links = new ArrayList<>();
        private final List<CorridorRun> corridors = new ArrayList<>();
        private final Map<Long, Integer> occupied = new HashMap<>();
        private final Set<Long> corridorCells = new HashSet<>();
        private final Set<String> usedPorts = new HashSet<>();
        private final Set<String> linkedPairs = new HashSet<>();
        private final Map<String, Integer> counts = new HashMap<>();
        /** 走廊模板候选 (id 与权重), 每段走廊按权重抽一个; 为空时走纯程序化地板。 */
        private final List<Assigner.TemplateOption> corridorOptions = new ArrayList<>();
        private int searchStates;
        private int evaluations;
        private String failure = "";
        private boolean terminal;
        private final long deadline;
        /** 逐步追踪钩子; 为 null 时完全不产生追踪开销。 */
        private final Trace trace;

        private Search(long seed, int targetRooms, Map<String, TemplateMeta> metas,
                List<Assigner.TemplateOption> options, List<Assigner.MandatoryRule> rules,
                RandomConfig config, RandomConfig.Limits limits, int baseY, Trace trace) {
            this.trace = trace;
            this.random = new Random(Seeds.mix(seed, 0x4C41594F5554L));
            this.limits = limits;
            this.targetRooms = targetRooms;
            this.metas = metas;
            this.options = options;
            this.rules = rules;
            this.config = config;
            this.baseY = baseY;
            this.deadline = System.nanoTime() + Math.max(1, limits.computeBudgetMs()) * 1_000_000L;
            for (Assigner.TemplateOption option : options) {
                counts.put(option.typeId(), 0);
            }
            collectCorridorOptions();
        }

        /** 收集合格直走廊模板: 显式 template-ref 优先, 否则按 corridor-types 或模板自带 weight。 */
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

        /** 按权重抽一个走廊模板 id; 无候选返回 null。 */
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
            List<RoomPlacement> roots = roots();
            if (roots.isEmpty()) {
                traceFinish(false, "no-root");
                return new Result(null, "no-root", 0);
            }
            if (trace != null) {
                trace.onStart(random.nextLong(), targetRooms, options.size());
            }
            roots = shuffledRoots(roots);
            for (RoomPlacement root : roots) {
                rooms.add(root);
                byId.put(root.nodeId(), root);
                counts.merge(root.typeId(), 1, Integer::sum);
                occupy(root);
                if (search()) {
                    Layout layout = finish();
                    traceFinish(true, "");
                    return new Result(layout, "", searchStates);
                }
                clear();
                if (terminal || "search-exhausted".equals(failure) || "budget".equals(failure)) {
                    break;
                }
            }
            String reason = failure.isBlank() ? "search-exhausted" : failure;
            traceFinish(false, reason);
            return new Result(null, reason, searchStates);
        }

        private void clear() {
            rooms.clear();
            byId.clear();
            corridorNodes.clear();
            corridorById.clear();
            links.clear();
            corridors.clear();
            occupied.clear();
            corridorCells.clear();
            usedPorts.clear();
            linkedPairs.clear();
            counts.replaceAll((key, value) -> 0);
        }

        private boolean search() {
            if (roomCount() == targetRooms) {
                return validFinal();
            }
            if (roomCount() > targetRooms || nodesExceeded()) {
                return false;
            }
            if (terminal) {
                return false;
            }
            if (remainingRoomNeed() > remainingRoomSlots()) {
                failure = "mandatory-capacity";
                return false;
            }
            Port port = choosePort();
            if (port == null) {
                if (trace != null) {
                    trace.onPrune(-1, "", "no-compatible-anchor");
                }
                if (!terminal) {
                    // 把"被哪条自定义规则堵死"带出去, 否则用户只看到 no-compatible-anchor
                    failure = lastLinkRuleReject.isEmpty()
                            ? "no-compatible-anchor" : "link-rule:" + lastLinkRuleReject;
                }
                return false;
            }
            List<Expansion> candidates = port.expansions();
            for (Expansion expansion : candidates) {
                if (searchStates >= config.spatial.maxSearchStates()) {
                    failure = "search-exhausted";
                    terminal = true;
                    return false;
                }
                searchStates++;
                if ((searchStates & 127) == 0 && System.nanoTime() > deadline) {
                    failure = "budget";
                    return false;
                }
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
            if (terminal) {
                return null;
            }
            Port best = null;
            // 遍历全部节点 (房间 + 走廊): 走廊的门与房间的门一样参与抽取,
            // 用完的门被 usedPorts 自动闭合, 不再出现在候选里
            for (Placement.Node node : allNodes()) {
                for (DoorAnchor anchor : node.meta().anchors()) {
                    if (usedPorts.contains(portKey(node.nodeId(), anchor.id()))) {
                        continue;
                    }
                    List<Expansion> candidates = constrained(expansions(node, anchor));
                    if (candidates.isEmpty()) {
                        continue;
                    }
                    Port candidate = new Port(node, anchor, candidates);
                    if (best == null || candidates.size() < best.expansions().size()) {
                        best = candidate;
                    }
                }
            }
            if (best != null && trace != null) {
                trace.onChoosePort(best.node().nodeId(), best.node().typeId(),
                        best.anchor().id(), best.expansions().size());
            }
            return best;
        }

        private List<Expansion> constrained(List<Expansion> input) {
            List<Expansion> result = new ArrayList<>();
            int remaining = targetRooms - roomCount();
            Set<String> forcedTypes = forcedTypes(remaining);
            boolean onlyLoops = false;
            for (Expansion expansion : input) {
                if (remaining == 0 && mandatoryValid() && expansion.loop()) {
                    onlyLoops = true;
                    break;
                }
            }
            for (Expansion expansion : input) {
                if (remaining == 0 && mandatoryValid() && !expansion.loop()) {
                    continue;
                }
                if (remaining <= 0 && !expansion.loop()) {
                    continue;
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
            if (onlyLoops) {
                return weighted(result);
            }
            return result.isEmpty() ? List.of() : prioritized(weighted(result));
        }

        /**
         * 按 room-types 的 priority 给候选排序: 数字小的先被尝试。
         *
         * <p>只影响"先铺谁", 不改变权重 —— 同一优先级内部仍按权重随机。未登记 priority
         * 的按 0 处理, 与不指定优先级同序。
         */
        /** 最近一次被哪条 link-rule 拒绝, 用于把失败原因报给用户。 */
        private String lastLinkRuleReject = "";

        /**
         * 该候选连接是否满足作用在两端门上的全部 link-rules。
         *
         * <p>规则绑定的是"from 那一端的门", 而回溯搜索中 parent/child 角色随扩展方向而定,
         * 因此两侧都要校验一次: 从 parent 侧看一次, 从 child 侧看一次。
         */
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

        private List<Expansion> prioritized(List<Expansion> source) {
            if (source.size() < 2) {
                return source;
            }
            // 先按优先级分组, 组内保持 weighted() 已算好的权重随机序
            Map<Integer, List<Expansion>> groups = new java.util.TreeMap<>();
            for (Expansion expansion : source) {
                groups.computeIfAbsent(priorityOf(expansion.child().typeId()),
                        key -> new ArrayList<>()).add(expansion);
            }
            List<Expansion> result = new ArrayList<>(source.size());
            for (List<Expansion> group : groups.values()) {
                result.addAll(group);
            }
            return result;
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

        private List<Expansion> expansions(Placement.Node parent, DoorAnchor parentAnchor) {
            if (++evaluations > config.spatial.maxSearchStates() * 4) {
                failure = "search-exhausted";
                terminal = true;
                return List.of();
            }
            List<Expansion> result = new ArrayList<>();
            String facing = parent.anchorFacing(parentAnchor);
            int[] from = parent.anchorWorld(parentAnchor);
            // 走廊节点: 它的门延伸出的是下一个结构 (房间或另一段走廊)。
            // 与房间走完全相同的展开规则 —— 这正是"每个门都是一个分支"的落点。
            for (Assigner.TemplateOption option : options) {
                if (option.maxCount() > 0 && counts.getOrDefault(option.typeId(), 0) >= option.maxCount()) {
                    continue;
                }
                TemplateMeta childMeta = metas.get(option.typeId());
                if (childMeta == null || childMeta.mask() == null) {
                    continue;
                }
                if (targetRooms - roomCount() <= 0) {
                    continue;
                }
                // 多门连接上限: 父节点已用门数加上本次要接的这一扇达到上限时, 不再接出。
                // usedPorts 只在 apply 时写入, 因此这里要把当前这扇门预判进去。
                // 超限时不产生这条候选, 搜索自然回退到其它分支重算该路线。
                if (usedDoorsOf(parent.nodeId()) + 1 > maxDoorsFor(parent.meta())) {
                    continue;
                }
                for (Transforms.Variant variant : variants(childMeta)) {
                    for (DoorAnchor childAnchor : childMeta.anchors()) {
                        if (!DoorCompatibility.from(parentAnchor).accepts(DoorCompatibility.from(childAnchor))) {
                            continue;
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
            if (config.spatial.loopChance() > 0) {
                addLoops(result, parent, parentAnchor, from, facing);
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
                // 程序楼梯: 每层抬升一格, 层数由门锚点 vertical-delta 声明, 无声明时固定 1 层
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
                        // 程序楼梯不使用走廊模板: 楼梯几何由步数与抬升决定, 模板铺不出斜向段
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
            // 直连与无模板走廊: 子房间门必须正对父门 (朝向相反)
            boolean straightAligned = TemplateModel.oppositeFacing(facing).equals(childFacing);
            // 有模板走廊: 走廊出口朝向由模板自身决定 (直角弯的出口是侧向), 子房间门只要
            // 与走廊出口相对即可, 不能在这里就按"必须正对父门"筛掉 —— 那样所有弯道模板
            // 连进入匹配的机会都没有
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
            // 走廊几何完全由模板决定: 取模板两扇门的局部坐标差作为 delta, 房间间距是
            // 模板几何的推论, 不再由 length-min/length-max 随机决定。
            String templateId = pickCorridorTemplate();
            TemplateMeta corridorMeta = templateId == null ? null : metas.get(templateId);
            int dx = TemplateModel.facingDx(facing);
            int dz = TemplateModel.facingDz(facing);
            int stairs = Math.abs(heightDiff);
            if (corridorMeta == null) {
                // 无走廊模板: 回退纯程序化地板, 距离仍由门与门的净空决定
                int length = Math.max(2, stairs + 2);
                List<CorridorCell> path = new ArrayList<>();
                int x = from[0];
                int y = from[1] - 1;
                int z = from[2];
                for (int i = 0; i < length + stairs; i++) {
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
            // 一切以门为准: 入口门是变换后朝向为"行进反方向"的那扇, 出口门是其余任意
            // 一扇门。两扇门不必相对, 也不必共线 —— 直角弯模板的两扇门朝向互相垂直,
            // 走到出口门位置后按出口门自己的朝向把子房间接出去, 走廊因此自然拐弯。
            // 与 room_1 三扇互不相对的门各自往外接房间是同一套规则。
            // 变体按该模板实际存在的门来选, 而不是先验地要求"模板必须能旋出某个固定朝向":
            // 直角弯模板在某个朝向下可能没有任何门指向行进反方向, 这时换变体而不是丢弃模板。
            Transforms.Variant corridorVariant = corridorVariantFor(corridorMeta, facing);
            if (corridorVariant == null) {
                return;
            }
            int[] entryWorld = {from[0] + dx, from[1] - 1, from[2] + dz};
            // 走廊本身就是一个子节点: 入口门贴父门, 其余门保持开放, 等下一轮 choosePort
            // 选中后继续延伸。这样十字走廊的 4 扇门都有机会各自接出房间。
            for (DoorAnchor entry : entryAnchorsOf(corridorMeta, corridorVariant, facing)) {
                Expansion expansion = corridorNodeExpansion(parent, parentAnchor, childMeta, variant,
                        childAnchor, facing, entryWorld, corridorMeta, corridorVariant, entry,
                        templateId, heightDiff, stairs,
                        expansionWeight(weight, stairs != 0));
                if (expansion != null) {
                    result.add(expansion);
                }
            }
        }

        /**
         * 父门 → 走廊节点。
         *
         * <p>走廊只按入口门平移一次, 出口门此刻还不知道会接谁 —— 它由下一轮 choosePort
         * 选中走廊的那扇门后决定。这正是"每个门都是一个分支": 走廊先落地, 剩下的门
         * 继续作为分支参与随机。
         */
        private Expansion corridorNodeExpansion(Placement.Node parent, DoorAnchor parentAnchor,
                TemplateMeta childMeta, Transforms.Variant childVariant, DoorAnchor childAnchor,
                String facing, int[] entryWorld, TemplateMeta corridorMeta,
                Transforms.Variant corridorVariant, DoorAnchor entry, String templateId,
                int heightDiff, int stairs, double weight) {
            int[] entryLocal = Transforms.transform(corridorMeta, corridorVariant,
                    entry.x(), entry.y(), entry.z());
            int[] origin = {entryWorld[0] - entryLocal[0], entryWorld[1] + 1 - entryLocal[1],
                    entryWorld[2] - entryLocal[2]};
            int nodeId = rooms.size() + corridorNodes.size();
            Placement.CorridorPlacement corridorNode = new Placement.CorridorPlacement(nodeId,
                    templateId, corridorMeta, corridorVariant, origin[0], origin[1], origin[2]);
            if (!validRoom(corridorNode, parent, false)) {
                return null;
            }
            List<CorridorCell> path = cellsAlongDoor(entryWorld, entryWorld, facing);
            CorridorRun run = new CorridorRun(-1, List.copyOf(path), parentAnchor.width(),
                    parentAnchor.height(), templateId, corridorVariant,
                    new CorridorRun.Entry(entry.x(), entry.y(), entry.z()));
            if (!validPath(run, parent, corridorNode)) {
                return null;
            }
            return new Expansion(parent, parentAnchor, corridorNode, entry, run,
                    stairs == 0 ? "corridor" : "staircase", heightDiff, false, weight);
        }

        /**
         * 按模板自身的两扇门几何拼出一段走廊, 并把子房间放到出口门外。
         *
         * <p>平移量由入口门唯一确定: origin = entryWorld - 变换后的入口门局部坐标。
         * 出口门的世界坐标随平移自动带出, 子房间门落在其正前方一格。全程只看门,
         * 不假设模板是直线、直角弯还是斜坡。
         */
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
            // 子房间的门必须与走廊出口相对: 弯道模板的出口是侧向的, 子房间门也随之侧向,
            // 走廊因此拐弯。这里的判定只看走廊出口, 不看父门朝向。
            if (!TemplateModel.oppositeFacing(exitFacing)
                    .equals(Transforms.transformFacing(childVariant, childAnchor.facing()))) {
                return null;
            }
            // exitWorld 已是可行走面 (origin 含 +1 抬升), 子房间门直接落在同高, 不再 +1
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

        /**
         * 按行进方向给走廊模板选变体。
         *
         * <p>变体只决定"哪扇门旋到哪边", 不决定形状: 找到一个变体能让模板上存在朝向为
         * 行进反方向的门即可。四个旋转逐一试, 全都试不到说明该模板在当前朝向下没有
         * 可接入的门 (例如纯竖向模板), 不是模板不合格。
         */
        private Transforms.Variant corridorVariantFor(String facing) {
            return corridorVariantFor(null, facing);
        }

        /** 同上, 但同时要求该变体下模板确有可用的入口门。 */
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

        /**
         * 该变体下所有可当入口的门: 变换后朝向等于行进反方向。
         *
         * <p>可能有多个 (模板对称时), 每个都是独立候选, 引擎按权重选。
         */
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

        /**
         * 该变体下所有可当出口的门: 除入口本身以外的任意一扇门。
         *
         * <p>出口门不再要求"朝向指向行进正方向"。直角弯模板的两扇门朝向互相垂直,
         * 入口门朝向行进反方向之后, 另一扇门指向的是侧向 —— 而这正是弯道: 走到出口门
         * 的位置, 再按<b>出口门自己的朝向</b>把子房间接出去, 走廊因此自然拐弯。
         * 与 room_1 三扇互不相对的门各自往外接房间是同一套规则。
         */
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

        /** 走廊模板占据的格子序列; 按 entry→exit 的行进方向逐格生成。 */
        /**
         * 走廊模板占据的格子序列, 从入口门到出口门逐格推进。
         *
         * <p>Y 跟随行进比例从入口高度过渡到出口高度: 走廊模板的两扇门可以不同高
         * (例如 corridor_2 一扇 y=0 一扇 y=4), 这段高差就是斜坡/台阶, 不能像过去那样
         * 把整条路径钉在入口高度上, 否则路径铺在低处而出口门在高处, 子房间接不上,
         * 该模板就永远验证失败、永远进不了成品。
         */
        /**
         * 走廊占位格: 从入口门沿出口门朝向推进到出口门。
         *
         * <p>占位格只用于引擎登记与冲突校验, 真正铺出的方块由模板真实掩码决定
         * (见 {@link CorridorAssembler#occupiedCells}), 因此这里不必复刻模板形状:
         * 只需沿门的延伸方向生成一条覆盖入口到出口的直线段。直角弯模板的入口与出口
         * 不共线时, 用"先沿入口行进轴、再沿出口朝向"的两段折线覆盖, 保证占位不漏。
         */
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
            // 沿 x 与 z 两轴依次推进, 每一格按已走路程占比插值高度
            int stepX = Integer.signum(dx);
            int stepZ = Integer.signum(dz);
            int done = 0;
            int y = entryFloorY;
            path.add(new CorridorCell(x, y, z, true));
            for (int i = 0; i < Math.abs(dx); i++) {
                x += stepX;
                done++;
                y = total == 0 ? exitFloorY
                        : entryFloorY + (int) Math.round((double) rise * done / total);
                path.add(new CorridorCell(x, y, z, true));
            }
            for (int i = 0; i < Math.abs(dz); i++) {
                z += stepZ;
                done++;
                y = total == 0 ? exitFloorY
                        : entryFloorY + (int) Math.round((double) rise * done / total);
                path.add(new CorridorCell(x, y, z, true));
            }
            return path;
        }

        private void addLoops(List<Expansion> result, Placement.Node parent, DoorAnchor parentAnchor,
                int[] from, String facing) {
            for (Placement.Node other : allNodes()) {
                if (other.nodeId() == parent.nodeId() || linkedPairs.contains(pairKey(parent.nodeId(), other.nodeId()))) {
                    continue;
                }
                // 环路闭合同样受多门上限约束: 父节点与目标节点任一侧再接一扇就超限时, 这条
                // 闭环候选不产生, 搜索回退重算其它路线。只拦单侧会让 multi-door=false 失效。
                if (usedDoorsOf(parent.nodeId()) + 1 > maxDoorsFor(parent.meta())
                        || usedDoorsOf(other.nodeId()) + 1 > maxDoorsFor(other.meta())) {
                    continue;
                }
                for (DoorAnchor otherAnchor : other.meta().anchors()) {
                    if (usedPorts.contains(portKey(other.nodeId(), otherAnchor.id()))
                            || !DoorCompatibility.from(parentAnchor).accepts(DoorCompatibility.from(otherAnchor))) {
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

        /**
         * 用走廊模板闭合一条环路。
         *
         * <p>环路同样只能由模板自身的几何决定: 整块模板按父门平移一次, 出口门落在哪就是哪。
         * 出口必须正好压在另一扇门的坐标上才算连上, 否则这条环不存在 —— 刚性模板掰不弯,
         * 过去那种「先按起止点算 L 形/直线路径, 再拿模板去铺」的做法在新模型下已无意义
         * (且会产出带 templateId 却没有 entry 的走廊段, 让占位校验解引用空指针)。
         */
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
            // 刚性模板的出口落在哪由模板自己决定, 因此要挨个试候选, 找那块出口正好压在
            // 目标门上的模板; 全都对不上说明这两间房之间放不下走廊, 该环路不成立。
            for (Assigner.TemplateOption option : corridorOptions) {
                CorridorRun run = straightRun(option.typeId(), metas.get(option.typeId()), variant,
                        fromFacing, entryWorld, to, parentAnchor);
                if (run != null && validPath(run, parent, other)) {
                    return run;
                }
            }
            return null;
        }

        /**
         * 按模板自身两门几何拼一段走廊; 出口落不到 to 或越出高差上限时返回 null。
         *
         * <p>入口与出口都按门朝向枚举, 不要求两门相对或共线。
         */
        private CorridorRun straightRun(String templateId, TemplateMeta meta, Transforms.Variant variant,
                String entryFacing, int[] entryWorld, int[] to, DoorAnchor parentAnchor) {
            if (meta == null) {
                return null;
            }
            for (DoorAnchor entry : entryAnchorsOf(meta, variant, entryFacing)) {
                for (DoorAnchor exit : exitAnchorsOf(meta, variant, entryFacing, entry)) {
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

        /** 按入口门与出口门拼一段走廊; 几何不合法时返回 null。 */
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

        /** 按入口门平移后, 出口门在世界中的坐标 (可行走面层)。 */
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
            String firstPort = portKey(expansion.parent().nodeId(), expansion.parentAnchor().id());
            String secondPort = portKey(expansion.child().nodeId(), expansion.childAnchor().id());
            boolean addedFirstPort = usedPorts.add(firstPort);
            boolean addedSecondPort = usedPorts.add(secondPort);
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
            links.add(link);
            linkedPairs.add(pairKey(link.parentNodeId(), link.childNodeId()));
            CorridorRun corridor = expansion.corridor();
            if (corridor != null) {
                corridor = new CorridorRun(corridors.size(), corridor.cells(),
                        corridor.sectionWidth(), corridor.sectionHeight(), corridor.templateId(),
                        corridor.variant(), corridor.entry());
                corridors.add(corridor);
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
                    expansion.child().typeId(), oldCount, roomCells, pathCells);
        }

        /** 把节点登记进对应的表: 房间进 rooms, 走廊进 corridorNodes。 */
        private void registerNode(Placement.Node node) {
            if (node.isRoom()) {
                RoomPlacement room = (RoomPlacement) node;
                rooms.add(room);
                byId.put(room.nodeId(), room);
            } else {
                Placement.CorridorPlacement corridor = (Placement.CorridorPlacement) node;
                corridorNodes.add(corridor);
                corridorById.put(corridor.nodeId(), corridor);
            }
        }

        private void unregisterNode(Placement.Node node) {
            if (node == null) {
                return;
            }
            if (node.isRoom()) {
                RoomPlacement room = (RoomPlacement) node;
                rooms.remove(room);
                byId.remove(room.nodeId());
            } else {
                Placement.CorridorPlacement corridor = (Placement.CorridorPlacement) node;
                corridorNodes.remove(corridor);
                corridorById.remove(corridor.nodeId());
            }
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
                usedPorts.remove(change.firstPort());
            }
            if (change.addedSecondPort()) {
                usedPorts.remove(change.secondPort());
            }
            if (change.addedNode() != null) {
                unregisterNode(change.addedNode());
                for (Long cell : change.roomCells()) {
                    occupied.remove(cell);
                }
                counts.put(change.typeId(), change.oldCount());
            }
        }

        private List<Long> occupy(Placement.Node room) {
            List<Long> added = new ArrayList<>();
            for (long[] entry : room.meta().mask().cellsList()) {
                int[] local = Transforms.transform(room.meta(), room.variant(),
                        TemplateModel.unpackX(entry[0]), TemplateModel.unpackY(entry[0]), TemplateModel.unpackZ(entry[0]));
                long packed = TemplateModel.packCell(room.originX() + local[0], room.originY() + local[1],
                        room.originZ() + local[2]);
                if (!occupied.containsKey(packed)) {
                    occupied.put(packed, room.nodeId());
                    added.add(packed);
                }
            }
            return added;
        }

        /**
         * 登记一段走廊在世界里占据的方块。
         *
         * <p>按走廊模板的真实体素登记, 而不是只登记路径中心线: 模板宽度通常大于 1,
         * 只登记中心线会让两侧体素既不登记也不校验, 直接盖进相邻房间。
         * 无模板的程序化地板退化为「中心线 + 门高」的柱体。
         */
        private List<Long> occupyPath(CorridorRun run, int sectionHeight) {
            List<Long> added = new ArrayList<>();
            for (int[] cell : corridorFootprint(run, sectionHeight)) {
                long packed = TemplateModel.packCell(cell[0], cell[1], cell[2]);
                if (corridorCells.add(packed)) {
                    added.add(packed);
                }
            }
            return added;
        }

        /**
         * 该段走廊实际占据的世界坐标。
         *
         * <p>有模板时用 {@link CorridorAssembler#occupiedCells}, 与最终铺装共用同一份原点与
         * 旋转, 保证「占位范围」与「铺出的方块」完全一致; 无模板时退化为路径柱体。
         */
        private List<int[]> corridorFootprint(CorridorRun run, int sectionHeight) {
            TemplateMeta meta = run.templateId() == null ? null : metas.get(run.templateId());
            if (meta != null) {
                List<int[]> cells = CorridorAssembler.occupiedCells(run, meta);
                if (!cells.isEmpty()) {
                    return cells;
                }
            }
            List<int[]> cells = new ArrayList<>();
            for (CorridorCell cell : run.cells()) {
                for (int y = 0; y <= sectionHeight; y++) {
                    cells.add(new int[] {cell.x(), cell.y() + y, cell.z()});
                }
            }
            return cells;
        }

        /**
         * 校验一个节点能否落在这里。
         *
         * <p>房间与走廊共用, 差异只有一条: <b>走廊不受水平间距 (horizontalMargin) 约束</b>。
         * 走廊必须紧贴房间门才能连通, 若也按房间间距判定, 所有合法的走廊连接都会被判死。
         * 走廊仍受垂直间距与真实掩码重叠约束, 不能穿进任何已有节点。
         */
        private boolean validRoom(Placement.Node candidate, Placement.Node parent, boolean direct) {
            if (candidate.meta().mask() == null || outOfBounds(candidate)) {
                return false;
            }
            boolean corridor = !candidate.isRoom();
            for (Placement.Node existing : allNodes()) {
                if (direct && existing.nodeId() == parent.nodeId()) {
                    continue;
                }
                if (maskOverlaps(candidate, existing)) {
                    return false;
                }
                // 贴边直连允许与 parent 共面; 走廊贴房间门同样是共面关系
                boolean touches = sharesBoundary(candidate, existing);
                if (direct && touches) {
                    continue;
                }
                if (!corridor && separatedBoxConflict(candidate, existing)) {
                    return false;
                }
                if (corridor && separatedBoxVerticalConflict(candidate, existing)) {
                    return false;
                }
            }
            for (long[] entry : candidate.meta().mask().cellsList()) {
                int[] local = Transforms.transform(candidate.meta(), candidate.variant(),
                        TemplateModel.unpackX(entry[0]), TemplateModel.unpackY(entry[0]), TemplateModel.unpackZ(entry[0]));
                long packed = TemplateModel.packCell(candidate.originX() + local[0], candidate.originY() + local[1],
                        candidate.originZ() + local[2]);
                if (occupied.containsKey(packed) || corridorCells.contains(packed)) {
                    return false;
                }
            }
            return true;
        }

        /** 两个节点的真实掩码是否有体素相交。 */
        private boolean maskOverlaps(Placement.Node a, Placement.Node b) {
            if (a.meta().mask() == null || b.meta().mask() == null) {
                return false;
            }
            for (long[] entry : a.meta().mask().cellsList()) {
                int[] world = Transforms.transform(a.meta(), a.variant(),
                        TemplateModel.unpackX(entry[0]), TemplateModel.unpackY(entry[0]),
                        TemplateModel.unpackZ(entry[0]));
                int[] local = Transforms.transformInverse(b.meta(), b.variant(),
                        a.originX() + world[0] - b.originX(),
                        a.originY() + world[1] - b.originY(),
                        a.originZ() + world[2] - b.originZ());
                if (b.meta().mask().has(local[0], local[1], local[2])) {
                    return true;
                }
            }
            return false;
        }

        /** 两个节点是否贴面 (任一方向相隔一格且在另外两轴上有重叠)。 */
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

        /** 走廊只按垂直间距判定, 水平方向必须允许紧贴。 */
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

        /**
         * 校验一段走廊能否落在这里。
         *
         * <p>校验范围是该段走廊模板的真实体素 (见 {@link #corridorFootprint}), 不是路径中心线。
         * 只校验中心线会漏掉模板两侧, 让走廊盖进房间却判为合法。
         */
        private boolean validPath(CorridorRun run, Placement.Node parent, Placement.Node child) {
            Set<Long> seen = new HashSet<>();
            for (int[] cell : corridorFootprint(run, run.sectionHeight())) {
                long packed = TemplateModel.packCell(cell[0], cell[1], cell[2]);
                if (!seen.add(packed) || corridorCells.contains(packed)) {
                    return false;
                }
                Integer owner = occupied.get(packed);
                if (owner != null && owner != parent.nodeId() && owner != child.nodeId()) {
                    return false;
                }
                if (maskAt(parent, cell[0], cell[1], cell[2])
                        || maskAt(child, cell[0], cell[1], cell[2])) {
                    return false;
                }
            }
            return true;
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
            // 走廊节点也有门, 未接上的门同样要按 door-policy 判定, 否则走廊会静默留洞
            for (Placement.Node node : allNodes()) {
                for (DoorAnchor anchor : node.meta().anchors()) {
                    if (!usedPorts.contains(portKey(node.nodeId(), anchor.id()))
                            && TemplateModel.POLICY_REJECT.equals(anchor.policyOrDefault(node.meta().doorPolicy()))) {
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
                    if (usedPorts.contains(portKey(node.nodeId(), anchor.id()))) {
                        continue;
                    }
                    open.add(new UnconnectedAnchor(node.nodeId(), node.typeId(), anchor.id(),
                            anchor.policyOrDefault(node.meta().doorPolicy()), node.anchorWorld(anchor),
                            node.anchorFacing(anchor), anchor.width(), anchor.height(), anchor.connectionKind()));
                }
            }
            return new Layout(List.copyOf(rooms), List.copyOf(corridors), List.copyOf(links),
                    List.copyOf(open), searchStates, List.copyOf(corridorNodes));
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
            // 走廊节点化后每段连接占一个节点, 容量按"每房间 1-2 段走廊"放宽, 否则容易触顶
            return targetRooms * 3 + 2;
        }

        private boolean nodesExceeded() {
            return rooms.size() + corridorNodes.size() >= nodeCapacity();
        }

        /** 全部可展开节点 (房间在前, 走廊在后), 供选门与终态校验遍历。 */
        private List<Placement.Node> allNodes() {
            List<Placement.Node> all = new ArrayList<>(rooms.size() + corridorNodes.size());
            all.addAll(rooms);
            all.addAll(corridorNodes);
            return all;
        }

        private Placement.Node nodeOf(int nodeId) {
            RoomPlacement room = byId.get(nodeId);
            if (room != null) {
                return room;
            }
            return corridorById.get(nodeId);
        }

        private boolean hasVerticalDeclaration(DoorAnchor first, DoorAnchor second) {
            return first.verticalDelta() != null && first.verticalDelta() != 0
                    || second.verticalDelta() != null && second.verticalDelta() != 0;
        }

        /**
         * 该结构允许的最大被连接门数: 逐模板配置优先, 否则用全局 multi-door。
         */
        private int maxDoorsFor(TemplateMeta meta) {
            Integer perTemplate = config.multiDoors.get(meta.id());
            return perTemplate != null ? perTemplate : config.corridor.maxDoorsPerStructure();
        }

        /** 该节点当前已被占用的门数。 */
        private int usedDoorsOf(int nodeId) {
            int count = 0;
            for (String port : usedPorts) {
                if (port.startsWith(nodeId + ":")) {
                    count++;
                }
            }
            return count;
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

        /**
         * 按门锚点落位一个节点。
         *
         * <p>房间与走廊都走这里: 模板是走廊类型就产出走廊节点, 否则产出房间节点。两者
         * 几何完全一致 (原点 = 目标 - 变换后的门局部坐标), 差别只在节点类型。
         */
        private Placement.Node placeAt(int nodeId, TemplateMeta meta, Transforms.Variant variant,
                DoorAnchor anchor, int[] target) {
            int[] local = Transforms.transform(meta, variant, anchor.x(), anchor.y(), anchor.z());
            int ox = target[0] - local[0];
            int oy = target[1] - local[1];
            int oz = target[2] - local[2];
            if (TemplateModel.TYPE_CORRIDOR.equals(meta.structureType())) {
                return new Placement.CorridorPlacement(nodeId, meta.id(), meta, variant, ox, oy, oz);
            }
            return new RoomPlacement(nodeId, meta.id(), meta, variant, ox, oy, oz);
        }

        /**
         * 水平走廊两端门的高差。
         *
         * <p>默认恒为 0: 门与门必须完整贴合, 同层房间的地板与门洞绝对齐平。楼层与高度差
         * 只由模板自身的门锚点 Y 位置决定 (例如玩家做的双层走廊, 两层门 Y 不同), 引擎不再
         * 随机抬升走廊, 否则同一层的房间会高矮不一且门与门错位。
         */
        private int chooseHeight(DoorAnchor parent, DoorAnchor child) {
            Integer explicit = parent.verticalDelta() != null ? parent.verticalDelta() : child.verticalDelta();
            return explicit != null ? explicit : 0;
        }

        /**
         * 该门锚点能否走走廊。
         *
         * <p>不再与固定配置截面比对: 门宽高由采集框选实测, 走廊截面直接跟随所用门,
         * 因此不同尺寸的门可以各自生成对应截面的走廊。
         */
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

        /** 展开候选的抽样权重; 竖向连接按 vertical-chance 缩放, 避免跨层段挤掉水平段。 */
        private double expansionWeight(int weight, boolean vertical) {
            double base = Math.max(1, weight);
            if (vertical) {
                base *= Math.max(0.01D, config.spatial.verticalChance() / 50.0D);
            }
            return base;
        }

        private List<Expansion> weighted(List<Expansion> source) {
            Map<Expansion, Double> scores = new HashMap<>();
            for (Expansion expansion : source) {
                double weight = Math.max(0.0001D, expansion.weight());
                scores.put(expansion, -Math.log(Math.max(Double.MIN_VALUE, random.nextDouble())) / weight);
            }
            List<Expansion> result = new ArrayList<>(source);
            result.sort((a, b) -> Double.compare(scores.get(a), scores.get(b)));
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

        private String portKey(int nodeId, String anchorId) {
            return nodeId + ":" + anchorId;
        }

        private String pairKey(int a, int b) {
            return Math.min(a, b) + ":" + Math.max(a, b);
        }

        private int valueOrZero(Integer first, Integer second) {
            return first != null ? first : second == null ? 0 : second;
        }
    }
}
