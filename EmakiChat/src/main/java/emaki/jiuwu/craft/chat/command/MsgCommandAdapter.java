package emaki.jiuwu.craft.chat.command;

import java.util.Collection;
import java.util.List;

import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;

/**
 * {@link BasicCommand} 适配器：把 /msg /tell /w /r 桥接到 {@link MsgCommandRouter}
 * (FR-33 三个入口显式注册为主命令, 保证玩家输入与 Tab 补全一致)。
 */
public final class MsgCommandAdapter implements BasicCommand {

    /** 命令模式: 发送 (/msg /tell /w) 或回复 (/r)。 */
    public enum Mode {
        SEND,
        REPLY
    }

    private final MsgCommandRouter router;
    private final Mode mode;
    private final String permission;

    public MsgCommandAdapter(MsgCommandRouter router, Mode mode, String permission) {
        this.router = router;
        this.mode = mode;
        this.permission = permission;
    }

    @Override
    public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
        if (mode == Mode.SEND) {
            router.routeSend(source.getSender(), args);
        } else {
            router.routeReply(source.getSender(), args);
        }
    }

    @Override
    public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
        if (mode == Mode.REPLY) {
            return List.of();
        }
        return args.length <= 1 ? router.suggestTargets(args.length == 0 ? "" : args[0]) : List.of();
    }

    @Override
    public boolean canUse(@NotNull CommandSender sender) {
        return sender.hasPermission(permission);
    }
}
