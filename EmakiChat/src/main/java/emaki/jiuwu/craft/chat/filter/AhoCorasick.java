package emaki.jiuwu.craft.chat.filter;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Aho-Corasick 多模式匹配自动机: 一次扫描命中词表中的全部词条 (FR-18/PERF-02)。
 *
 * <p>构建 O(总词长), 匹配 O(文本长 + 命中数), 使 10 万词条对单条消息的匹配不随词表规模
 * 线性放大。构建在写时复制快照上进行, 聊天回调只读不重建 (3.8 全局状态写时复制)。</p>
 */
public final class AhoCorasick {

    private static final class Node {
        final Map<Character, Node> children = new HashMap<>();
        Node fail;
        final List<Integer> outputs = new ArrayList<>();
    }

    private final Node root;
    private final int patternCount;

    private AhoCorasick(Node root, int patternCount) {
        this.root = root;
        this.patternCount = patternCount;
    }

    /** 构建自动机。空词条被忽略; 重复词条按首次出现的索引输出。 */
    public static AhoCorasick build(List<String> patterns) {
        Node root = new Node();
        int count = 0;
        for (int index = 0; index < patterns.size(); index++) {
            String pattern = patterns.get(index);
            if (pattern == null || pattern.isEmpty()) {
                continue;
            }
            Node node = root;
            for (int position = 0; position < pattern.length(); position++) {
                node = node.children.computeIfAbsent(pattern.charAt(position), key -> new Node());
            }
            node.outputs.add(index);
            count++;
        }
        Deque<Node> queue = new ArrayDeque<>();
        for (Node child : root.children.values()) {
            child.fail = root;
            queue.add(child);
        }
        while (!queue.isEmpty()) {
            Node current = queue.poll();
            for (Map.Entry<Character, Node> entry : current.children.entrySet()) {
                Node child = entry.getValue();
                Node fallback = current.fail;
                while (fallback != root && !fallback.children.containsKey(entry.getKey())) {
                    fallback = fallback.fail;
                }
                child.fail = fallback.children.getOrDefault(entry.getKey(), root);
                child.outputs.addAll(child.fail.outputs);
                queue.add(child);
            }
        }
        return new AhoCorasick(root, count);
    }

    /** {@return 自动机中实际装载的模式条数} */
    public int patternCount() {
        return patternCount;
    }

    /**
     * 扫描文本, 返回命中的词条索引集合。
     *
     * @param text 归一化后的文本
     * @return 命中的词条索引 (构建时的输入序号), 无命中为空集
     */
    public Set<Integer> match(String text) {
        Set<Integer> hits = new LinkedHashSet<>();
        if (text == null || text.isEmpty() || patternCount == 0) {
            return hits;
        }
        Node node = root;
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            while (node != root && !node.children.containsKey(character)) {
                node = node.fail;
            }
            node = node.children.getOrDefault(character, root);
            if (!node.outputs.isEmpty()) {
                hits.addAll(node.outputs);
            }
        }
        return hits;
    }
}
