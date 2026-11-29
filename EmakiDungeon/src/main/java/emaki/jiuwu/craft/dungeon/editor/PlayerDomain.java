package emaki.jiuwu.craft.dungeon.editor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 玩家所在的"域": 主世界、编辑世界或预览世界。
 *
 * <p>这是玩家与编辑器/预览交互状态的<b>唯一事实源</b>。过去"在不在编辑器里"由会话表、
 * 会话 ready 标志、世界引用、副本锁、返回点、玩家实际所在世界、预览登记、采集会话
 * 七处各自记一份, 每条路径只看其中一两个副本来推断, 预览与编辑世界来回切换时各副本
 * 翻转时序不同步, 补丁越打越多。
 *
 * <p>现在任何路径要改变玩家所处位置 (进编辑器、退编辑器、进预览、退预览), 都必须经
 * {@link EditorService} 走一次 {@link #transition} 迁移; 迁移用 CAS, 非法的起点直接拒绝。
 * 其他代码判断"玩家在哪个域"只读这里, 不再各自推断。
 *
 * <p>线程安全: 单个 {@link State} 不可变, 整表用 ConcurrentHashMap, 迁移用 {@code compute}
 * 串行化, 任意线程读写一致。
 */
public final class PlayerDomain {

    /** 玩家当前所处的域。 */
    public enum Kind {
        /** 主世界 (或其他非编辑/预览世界), 没有任何编辑器上下文。 */
        MAIN,
        /** 在编辑世界里, 持有一个编辑会话。 */
        EDITING,
        /** 从编辑世界进预览世界看生成结果; 编辑会话仍然挂着, 回去后继续编辑。 */
        PREVIEWING
    }

    /**
     * 一个玩家此刻的域状态。
     *
     * @param kind          域
     * @param dungeonId     编辑/预览所针对的副本; MAIN 时为 null
     * @param worldName     此域对应的 Bukkit 世界名 (EDITING=编辑世界, PREVIEWING=预览世界); MAIN 时为 null
     * @param editWorldName 持有编辑会话时的编辑世界名; PREVIEWING 时仍保留, 回去要用; MAIN 时为 null
     */
    public record State(Kind kind, String dungeonId, String worldName, String editWorldName) {

        public static final State MAIN = new State(Kind.MAIN, null, null, null);

        public boolean is(Kind expected) {
            return kind == expected;
        }

        /** 该域是否持有编辑会话 (EDITING 与 PREVIEWING 都算)。 */
        public boolean hasEditor() {
            return kind != Kind.MAIN;
        }
    }

    private final Map<UUID, State> domains = new ConcurrentHashMap<>();

    /** 读取玩家当前域; 未登记即 MAIN。 */
    public State of(UUID playerId) {
        return playerId == null ? State.MAIN : domains.getOrDefault(playerId, State.MAIN);
    }

    /** 玩家是否持有编辑会话 (含预览中)。 */
    public boolean hasEditor(UUID playerId) {
        return of(playerId).hasEditor();
    }

    /** 玩家是否正处于指定副本的编辑/预览域。 */
    public boolean editing(UUID playerId, String dungeonId) {
        State state = of(playerId);
        return state.hasEditor() && state.dungeonId() != null && state.dungeonId().equals(dungeonId);
    }

    /**
     * 把玩家迁入编辑域。
     *
     * @return 迁移成功返回 true; 玩家已在编辑/预览域时拒绝 (调用方须先退出)
     */
    public boolean enterEditing(UUID playerId, String dungeonId, String worldName) {
        if (playerId == null || dungeonId == null || worldName == null) {
            return false;
        }
        Boolean[] ok = new Boolean[1];
        domains.compute(playerId, (key, current) -> {
            if (current != null && current.hasEditor()) {
                ok[0] = false;
                return current;
            }
            ok[0] = true;
            return new State(Kind.EDITING, dungeonId, worldName, worldName);
        });
        return Boolean.TRUE.equals(ok[0]);
    }

    /** 编辑域内切换到预览: 预览期间仍记着编辑世界名, 回去时用它恢复。 */
    public boolean toPreview(UUID playerId, String previewWorld) {
        if (playerId == null || previewWorld == null) {
            return false;
        }
        Boolean[] ok = new Boolean[1];
        domains.compute(playerId, (key, current) -> {
            if (current == null || !current.is(Kind.EDITING)) {
                ok[0] = false;
                return current;
            }
            ok[0] = true;
            return new State(Kind.PREVIEWING, current.dungeonId(), previewWorld, current.editWorldName());
        });
        return Boolean.TRUE.equals(ok[0]);
    }

    /** 预览结束回到编辑域: 用记住的编辑世界名恢复。 */
    public boolean fromPreview(UUID playerId) {
        if (playerId == null) {
            return false;
        }
        Boolean[] ok = new Boolean[1];
        domains.compute(playerId, (key, current) -> {
            if (current == null || !current.is(Kind.PREVIEWING)) {
                ok[0] = false;
                return current;
            }
            ok[0] = true;
            return new State(Kind.EDITING, current.dungeonId(), current.editWorldName(),
                    current.editWorldName());
        });
        return Boolean.TRUE.equals(ok[0]);
    }

    /**
     * 离开编辑/预览域回到主世界。
     *
     * <p>不校验起点: 退出编辑器是"无论如何都要回到 MAIN"的兜底动作, 任何状态都允许离开。
     *
     * @return 离开前的域; 本来就在 MAIN 时返回 MAIN
     */
    public State leave(UUID playerId) {
        if (playerId == null) {
            return State.MAIN;
        }
        State[] before = new State[1];
        domains.computeIfPresent(playerId, (key, current) -> {
            before[0] = current;
            return null;
        });
        return before[0] == null ? State.MAIN : before[0];
    }

    /** 玩家当前是否在预览域, 且预览世界名匹配。 */
    public boolean previewingIn(UUID playerId, String worldName) {
        State state = of(playerId);
        return state.is(Kind.PREVIEWING) && worldName != null && worldName.equals(state.worldName());
    }

    /** 清空全部 (插件停用)。 */
    public void clear() {
        domains.clear();
    }
}
