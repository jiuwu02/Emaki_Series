package emaki.jiuwu.craft.chat.filter;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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

    public int patternCount() {
        return patternCount;
    }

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
