package emaki.jiuwu.craft.corelib.api.gui;

import emaki.jiuwu.craft.corelib.api.gui.GuiTemplateParser;

import emaki.jiuwu.craft.corelib.api.gui.GuiTemplate;

import java.io.File;
import java.util.Map;
import java.util.logging.Level;

import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.corelib.api.yaml.YamlDirectoryLoader;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.log.LogTags;

public class GuiTemplateLoader extends YamlDirectoryLoader<GuiTemplate> {

    public GuiTemplateLoader(JavaPlugin plugin) {
        super(plugin);
    }

    @Override
    protected String directoryName() {
        return "gui";
    }

    @Override
    protected String typeName() {
        return "gui";
    }

    @Override
    protected GuiTemplate parse(File file, YamlSection configuration) {
        return GuiTemplateParser.parse(configuration, message -> {
            issues.add(file.getName() + ": " + message);
            LogTags.send(plugin, LogTag.GUI, Level.WARNING, "gui.template_parse_failed",
                    Map.of("file", file.getName(), "error", message));
        });
    }

    @Override
    protected String idOf(GuiTemplate value) {
        return value.id();
    }
}
