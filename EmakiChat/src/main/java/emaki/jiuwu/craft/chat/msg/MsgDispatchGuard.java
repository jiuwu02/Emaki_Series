package emaki.jiuwu.craft.chat.msg;

import java.util.Locale;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import emaki.jiuwu.craft.chat.config.AppConfig;
import emaki.jiuwu.craft.corelib.api.command.CommandMapGuard;

public final class MsgDispatchGuard implements AutoCloseable {

    private static final String[] TARGETS = { "msg", "tell", "w" };

    private final MsgService msgService;
    private final Supplier<AppConfig> config;
    private CommandMapGuard.Handle handle;

    public MsgDispatchGuard(MsgService msgService, Supplier<AppConfig> config) {
        this.msgService = msgService;
        this.config = config;
    }

    public void install() {
        CommandMapGuard guard = emaki.jiuwu.craft.corelib.api.EmakiCoreLibApi.commandMapGuard();
        if (guard == null) {
            return;
        }
        handle = guard.install(interceptor());
    }

    private BiPredicate<CommandSender, String> interceptor() {
        return (sender, rawCommandLine) -> {
            try {
                return intercept(sender, rawCommandLine);
            } catch (Throwable ignored) {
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

    @Override
    public void close() {
        if (handle != null) {
            handle.close();
            handle = null;
        }
    }
}
