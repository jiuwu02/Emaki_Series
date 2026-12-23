package emaki.jiuwu.craft.skills.loader;

import java.io.File;
import java.util.Map;

import org.bukkit.plugin.java.JavaPlugin;

import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.yaml.YamlDirectoryLoader;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;
import emaki.jiuwu.craft.skills.model.LocalResourceDefinition;

public final class LocalResourceDefinitionLoader extends YamlDirectoryLoader<LocalResourceDefinition> {

    public LocalResourceDefinitionLoader(JavaPlugin plugin) {
        super(plugin);
    }

    @Override
    protected String directoryName() {
        return "resources";
    }

    @Override
    protected String typeName() {
        return localized("loader.type.resource");
    }

    @Override
    protected LocalResourceDefinition parse(File file, YamlSection configuration) {
        if (configuration == null) {
            issue("loader.invalid_config", Map.of("type", typeName(), "file", file == null ? "-" : file.getName()));
            return null;
        }
        String id = Texts.lower(configuration.getString("id"));
        if (Texts.isBlank(id)) {
            onBlankId(file);
            return null;
        }

        return new LocalResourceDefinition(
                id,
                configuration.getString("display_name", id),
                configuration.getDouble("max", 100D),
                configuration.getDouble("default_current", 100D),
                configuration.getDouble("regen_amount", 0D),
                configuration.getInt("regen_interval_ticks", 0),
                configuration.getDouble("clamp_min", 0D),
                configuration.getDouble("clamp_max", 0D)
        );
    }

    public LocalResourceDefinition parseDefinition(File file, YamlSection configuration) {
        return parse(file, configuration);
    }

    @Override
    protected String idOf(LocalResourceDefinition value) {
        return value.id();
    }
}
