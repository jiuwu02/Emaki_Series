package emaki.jiuwu.craft.corelib.gui.packet;

import java.util.logging.Logger;

import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.corelib.api.scheduling.EmakiScheduling;
import emaki.jiuwu.craft.corelib.api.gui.GuiBackendRegistry;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import java.util.logging.Level;

public final class PacketBackendInstaller {

    public static final String BACKEND_NAME = "packet";

    private PacketBackendInstaller() {
    }

    public static boolean install(JavaPlugin coreLib,
            GuiBackendRegistry registry,
            EmakiScheduling scheduling) {
        Logger logger = coreLib.getLogger();
        registry.register(BACKEND_NAME, new PacketGuiBackend(coreLib, scheduling));
        LogTags.send(logger, LogTag.GUI, Level.INFO, "gui.packet_backend_registered");
        return true;
    }
}
