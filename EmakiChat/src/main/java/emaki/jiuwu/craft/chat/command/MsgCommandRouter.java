package emaki.jiuwu.craft.chat.command;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.command.CommandSender;

import emaki.jiuwu.craft.chat.msg.MsgService;
import emaki.jiuwu.craft.corelib.log.LogTag;
import emaki.jiuwu.craft.corelib.service.MessageService;

/**
 * 私聊命令分发 (5.1): /msg /tell /w 与 /r 的统一入口 (FR-33 三入口行为一致, M3-A1)。
 */
public final class MsgCommandRouter {

    private final MsgService msgService;
    private final MessageService messages;

    public MsgCommandRouter(MsgService msgService, MessageService messages) {
        this.msgService = msgService;
        this.messages = messages;
    }

    /** /msg /tell /w: {@code <player> <message...>}。 */
    public void routeSend(CommandSender sender, String[] args) {
        if (args.length < 2) {
            messages.send(sender, LogTag.COMMAND, "command.usage", MapUsage.SEND);
            return;
        }
        msgService.sendFromCommand(sender, args[0], join(args, 1));
    }

    /** /r: {@code <message...>} 回复最近对端 (FR-35)。 */
    public void routeReply(CommandSender sender, String[] args) {
        if (args.length < 1) {
            messages.send(sender, LogTag.COMMAND, "command.usage", MapUsage.REPLY);
            return;
        }
        msgService.replyFromCommand(sender, join(args, 0));
    }

    /** Tab 补全: 在线玩家名。 */
    public List<String> suggestTargets(String prefix) {
        List<String> result = new ArrayList<>();
        String lower = prefix.toLowerCase(java.util.Locale.ROOT);
        for (org.bukkit.entity.Player player : org.bukkit.Bukkit.getOnlinePlayers()) {
            if (player.getName().toLowerCase(java.util.Locale.ROOT).startsWith(lower)) {
                result.add(player.getName());
            }
        }
        return result;
    }

    private static String join(String[] args, int from) {
        return String.join(" ", java.util.Arrays.copyOfRange(args, from, args.length));
    }

    /** 用法模板参数。 */
    private static final class MapUsage {
        static final java.util.Map<String, String> SEND = java.util.Map.of("usage", "msg <player> <message>");
        static final java.util.Map<String, String> REPLY = java.util.Map.of("usage", "r <message>");
    }
}
