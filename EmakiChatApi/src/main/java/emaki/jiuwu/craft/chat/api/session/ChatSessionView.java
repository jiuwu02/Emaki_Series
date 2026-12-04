package emaki.jiuwu.craft.chat.api.session;

/**
 * 会话 (频道) 只读视图。
 *
 * <p>「会话」即 EmakiChat 的一个频道 ({@code chatId} = 频道 id)。本视图为查询快照,
 * 不随服务器状态实时变化; 需要最新值时重新查询。</p>
 *
 * @param chatId     会话/频道 id (如 {@code global})
 * @param display    显示名
 * @param scopeType  范围类型: {@code global} / {@code world} / {@code radius} / {@code permission} / {@code team}
 * @param scopeValue 范围参数 (radius 为半径, permission 为权限节点, 其余为空)
 * @param enabled    是否启用
 * @param forced     是否强制接收 (不可被玩家关闭)
 * @param receivers  当前在线接收者数量 (按可见性计算的近似快照)
 * @param queued     该会话待投递消息队列长度
 * @param listeners  该会话绑定的事件监听器数量
 * @param tasks      该会话绑定的回调任务数量
 */
public record ChatSessionView(String chatId, String display, String scopeType, String scopeValue,
        boolean enabled, boolean forced, int receivers, long queued, int listeners, int tasks) {

    public ChatSessionView {
        chatId = chatId == null ? "" : chatId;
        display = display == null ? "" : display;
        scopeType = scopeType == null ? "" : scopeType;
        scopeValue = scopeValue == null ? "" : scopeValue;
    }
}
