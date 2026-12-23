package emaki.jiuwu.craft.corelib.api.matcher;
import emaki.jiuwu.craft.corelib.api.matcher.MaterialRequest;
import emaki.jiuwu.craft.corelib.api.matcher.ItemRequirement;
import emaki.jiuwu.craft.corelib.api.matcher.ComponentMatcherSupport;
import emaki.jiuwu.craft.corelib.api.matcher.MatchContext;

import emaki.jiuwu.craft.corelib.api.matcher.MaterialAllocation;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Function;

import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import emaki.jiuwu.craft.corelib.api.item.ItemComponentSnapshotScope;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import java.util.Map;
import java.util.logging.Level;

public final class MaterialAllocator {

    private MaterialAllocator() {
    }

    public static @NotNull MaterialAllocation allocate(@NotNull List<MaterialRequest> requests,
            @NotNull List<ItemStack> stacks,
            @NotNull Function<ItemStack, MatchContext> contextFactory) {
        List<ItemStack> candidates = usableStacks(stacks);
        try (ItemComponentSnapshotScope _ = ItemComponentSnapshotScope.open()) {
            return solve(requests, candidates, contextFactory);
        }
    }

    public static int maxBatch(@NotNull List<MaterialRequest> requests,
            @NotNull List<ItemStack> stacks,
            @NotNull Function<ItemStack, MatchContext> contextFactory,
            int batchCeiling) {
        if (batchCeiling <= 0) {
            return 0;
        }
        List<ItemStack> candidates = usableStacks(stacks);
        try (ItemComponentSnapshotScope _ = ItemComponentSnapshotScope.open()) {
            if (!solve(scale(requests, 1), candidates, contextFactory).satisfied()) {
                return 0;
            }
            int feasible = 1;
            int low = 2;
            int high = batchCeiling;
            while (low <= high) {
                int middle = low + (high - low) / 2;
                if (solve(scale(requests, middle), candidates, contextFactory).satisfied()) {
                    feasible = middle;
                    low = middle + 1;
                } else {
                    high = middle - 1;
                }
            }
            return feasible;
        }
    }

    private static List<MaterialRequest> scale(List<MaterialRequest> requests, int batch) {
        List<MaterialRequest> scaled = new ArrayList<>(requests.size());
        for (MaterialRequest request : requests) {
            scaled.add(new MaterialRequest(request.requirement(), request.quantity() * batch,
                    request.materialId(), request.requirementId(), request.countKey(), request.slotId(), request.auditId()));
        }
        return scaled;
    }

    private static List<ItemStack> usableStacks(List<ItemStack> stacks) {
        List<ItemStack> candidates = new ArrayList<>(stacks.size());
        for (ItemStack stack : stacks) {
            if (stack != null && !stack.getType().isAir() && stack.getAmount() > 0) {
                candidates.add(stack);
            }
        }
        return candidates;
    }

    private static MaterialAllocation solve(List<MaterialRequest> requests,
            List<ItemStack> stacks,
            Function<ItemStack, MatchContext> contextFactory) {
        int requestCount = requests.size();
        int stackCount = stacks.size();
        int required = 0;
        for (MaterialRequest request : requests) {
            required += request.quantity();
        }
        if (required == 0) {
            return MaterialAllocation.success(List.of());
        }

        int source = 0;
        int sink = 1 + stackCount + requestCount;
        int nodeCount = sink + 1;
        int[][] capacity = new int[nodeCount][nodeCount];

        for (int stackIndex = 0; stackIndex < stackCount; stackIndex++) {
            capacity[source][stackNode(stackIndex)] = stacks.get(stackIndex).getAmount();
        }
        for (int requestIndex = 0; requestIndex < requestCount; requestIndex++) {
            capacity[requestNode(stackCount, requestIndex)][sink] = requests.get(requestIndex).quantity();
        }
        for (int stackIndex = 0; stackIndex < stackCount; stackIndex++) {
            ItemStack stack = stacks.get(stackIndex);
            MatchContext context = contextFactory.apply(stack);
            if (context == null) {
                continue;
            }
            for (int requestIndex = 0; requestIndex < requestCount; requestIndex++) {
                if (requests.get(requestIndex).quantity() <= 0) {
                    continue;
                }
                if (testRequirement(requests.get(requestIndex).requirement(), context)) {
                    capacity[stackNode(stackIndex)][requestNode(stackCount, requestIndex)] = stack.getAmount();
                }
            }
        }

        int[][] flow = new int[nodeCount][nodeCount];
        int totalFlow = 0;
        while (true) {
            int[] parents = findAugmentingPath(capacity, flow, source, sink, nodeCount);
            if (parents == null) {
                break;
            }
            int bottleneck = Integer.MAX_VALUE;
            for (int node = sink; node != source; node = parents[node]) {
                int previous = parents[node];
                bottleneck = Math.min(bottleneck, capacity[previous][node] - flow[previous][node]);
            }
            for (int node = sink; node != source; node = parents[node]) {
                int previous = parents[node];
                flow[previous][node] += bottleneck;
                flow[node][previous] -= bottleneck;
            }
            totalFlow += bottleneck;
        }

        List<MaterialAllocation.Assignment> assignments = new ArrayList<>();
        for (int stackIndex = 0; stackIndex < stackCount; stackIndex++) {
            for (int requestIndex = 0; requestIndex < requestCount; requestIndex++) {
                int amount = flow[stackNode(stackIndex)][requestNode(stackCount, requestIndex)];
                if (amount > 0) {
                    MaterialRequest request = requests.get(requestIndex);
                    assignments.add(new MaterialAllocation.Assignment(requestIndex, stacks.get(stackIndex), amount,
                            request.materialId(), request.requirementId(), request.countKey(), request.slotId(), request.auditId()));
                }
            }
        }
        if (totalFlow == required) {
            return MaterialAllocation.success(assignments);
        }
        List<MaterialAllocation.Shortage> shortages = new ArrayList<>();
        for (int requestIndex = 0; requestIndex < requestCount; requestIndex++) {
            int allocated = flow[requestNode(stackCount, requestIndex)][sink];
            int requestQuantity = requests.get(requestIndex).quantity();
            if (allocated < requestQuantity) {
                MaterialRequest request = requests.get(requestIndex);
                shortages.add(new MaterialAllocation.Shortage(requestIndex, requestQuantity, allocated,
                        request.materialId(), request.requirementId(), request.countKey(), request.slotId(), request.auditId()));
            }
        }
        return MaterialAllocation.failure(assignments, shortages);
    }

    private static boolean testRequirement(ItemRequirement requirement, MatchContext context) {
        try {
            return requirement.test(context);
        } catch (RuntimeException exception) {
            LogTags.send(ComponentMatcherSupport.LOGGER, LogTag.MATCHER, Level.WARNING, "matcher.requirement_exception", Map.of("error", exception.getClass().getSimpleName()));
            return false;
        }
    }

    private static int[] findAugmentingPath(int[][] capacity, int[][] flow, int source, int sink, int nodeCount) {
        int[] parents = new int[nodeCount];
        boolean[] visited = new boolean[nodeCount];
        for (int node = 0; node < nodeCount; node++) {
            parents[node] = -1;
        }
        visited[source] = true;
        Deque<Integer> queue = new ArrayDeque<>();
        queue.add(source);
        while (!queue.isEmpty()) {
            int current = queue.poll();
            for (int next = 0; next < nodeCount; next++) {
                if (visited[next] || capacity[current][next] - flow[current][next] <= 0) {
                    continue;
                }
                visited[next] = true;
                parents[next] = current;
                if (next == sink) {
                    return parents;
                }
                queue.add(next);
            }
        }
        return null;
    }

    private static int stackNode(int stackIndex) {
        return 1 + stackIndex;
    }

    private static int requestNode(int stackCount, int requestIndex) {
        return 1 + stackCount + requestIndex;
    }
}
