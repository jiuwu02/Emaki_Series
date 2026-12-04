package emaki.jiuwu.craft.chat.msg;

import java.util.Locale;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.chat.config.AppConfig;
import emaki.jiuwu.craft.corelib.api.command.CommandMapGuard;

/**
 * 私聊派发兜底 (FR-39, 3.5 第二层): 经 {@link CommandMapGuard} 安装拦截器, 让插件代发的
 * {@code /msg /tell /w} 同样走本插件私聊链路, 不绕过注册直接命中原版命令。
 *
 * <p>硬约束 (3.5): 拦截器在发出派发的任意线程被调用 —— 本实现只解析命令行文本并调用
 * {@link MsgService} 的线程安全入口 (并发快照 + Adventure 投递 + 非阻塞审计), 不触碰
 * Bukkit 世界/实体对象。守卫句柄在停用流程 {@link #close()} 撤销 (R-15)。</p>
 */
public final class MsgDispatchGuard implements AutoCloseable {

    private static final String[] TARGETS = { "msg", "tell", "w" };

    private final MsgService msgService;
    private final Supplier<AppConfig> config;
    private CommandMapGuard.Handle handle;

    public MsgDispatchGuard(MsgService msgService, Supplier<AppConfig> config) {
        this.msgService = msgService;
        this.config = config;
    }

    /** 安装派发拦截器; 无 CommandMapGuard 能力时跳过 (第一层命令仍可用)。 */
    public void install() {
        CommandMapGuard guard = emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi.commandMapGuard();
        if (guard == null) {
            return;
        }
        handle = guard.install(interceptor());
    }

    /** 拦截器本体 (线程安全)。 */
    private BiPredicate<CommandSender, String> interceptor() {
        return (sender, rawCommandLine) -> {
            try {
                return intercept(sender, rawCommandLine);
            } catch (Throwable ignored) {
                // 拦截器异常绝不能中断派发: 放行给原命令处理
                return false;
            }
        };
    }

    private boolean intercept(CommandSender sender, String rawCommandLine) {
        if (!config.get().msgSection().interceptVanilla() || rawCommandLine == null) {
            return false;
        }
        String line = rawCommandLine.startsWith("/") ? rawCommandLine.substring(1) : rawCommandLine;
        int firstSpace = line.indexOf(' ');
        if (firstSpace <= 0) {
            return false;
        }
        String command = line.substring(0, firstSpace).toLowerCase(Locale.ROOT);
        if (!isPrivateCommand(command)) {
            return false;
        }
        int secondSpace = line.indexOf(' ', firstSpace + 1);
        if (secondSpace <= 0) {
            return false;
        }
        String targetName = line.substring(firstSpace + 1, secondSpace);
        String text = line.substring(secondSpace + 1);
        if (targetName.isBlank() || text.isBlank()) {
            return false;
        }
        msgService.sendFromCommand(sender, targetName, text);
        return true;
    }

    private static boolean isPrivateCommand(String command) {
        for (String target : TARGETS) {
            if (target.equals(command)) {
                return true;
            }
        }
        return false;
    }

    /** 撤销守卫句柄 (onDisable 收尾)。 */
    @Override
    public void close() {
        if (handle != null) {
            handle.close();
            handle = null;
        }
    }
}
