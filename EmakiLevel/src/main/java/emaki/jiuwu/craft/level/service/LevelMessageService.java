package emaki.jiuwu.craft.level.service;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import net.kyori.adventure.text.Component;

import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.corelib.api.log.EmakiLog;
import emaki.jiuwu.craft.corelib.api.log.LogTagType;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import emaki.jiuwu.craft.corelib.api.yaml.YamlFiles;
import emaki.jiuwu.craft.corelib.api.yaml.YamlSection;

public final class LevelMessageService implements MessageAccess {

    private final JavaPlugin plugin;
    private String language = "zh_CN";
    private YamlSection messages = YamlFiles.load("");
    private YamlSection fallbackMessages = YamlFiles.load("");

    public LevelMessageService(JavaPlugin plugin) {
        this.plugin = plugin;
        EmakiLog.registerPrefix(plugin.getName(), this::logPrefix);
        LogTags.register(plugin.getName(), this::message);
    }

    public void load(String language) {
        this.language = Texts.isBlank(language) ? "zh_CN" : Texts.trim(language);
        fallbackMessages = YamlFiles.loadResource(plugin, "lang/" + this.language + ".yml");
        File file = plugin.getDataFolder().toPath().resolve("lang").resolve(this.language + ".yml").toFile();
        messages = YamlFiles.load(file);
    }

    @Override
    public String messageOrFallback(String key, String fallback) {
        String value = message(key);
        return Texts.isBlank(value) || key.equals(value) ? fallback : value;
    }

    @Override
    public String messageOrFallback(String key, Map<String, ?> replacements, String fallback) {
        String value = message(key, replacements);
        return Texts.isBlank(value) || key.equals(value) ? fallback : value;
    }

    @Override
    public Component render(String text) {
        return MiniMessages.parse(text);
    }

    @Override
    public String renderDiagnostic(Object diagnostic) {
        return String.valueOf(diagnostic);
    }

    @Override
    public String renderDiagnostic(String reasonKey, Map<String, ?> args) {
        return message(reasonKey, args);
    }

    @Override
    public String renderFirstDiagnosticText(List<?> diagnostics) {
        return diagnostics == null || diagnostics.isEmpty() ? "" : renderDiagnostic(diagnostics.get(0));
    }

    @Override
    public void send(CommandSender sender, Object tag, String key) {
        send(sender, tag, key, Map.of());
    }

    @Override
    public void send(CommandSender sender, Object tag, String key, Map<String, ?> replacements) {
        LogTagType typed = tag instanceof LogTagType value ? value : null;
        sendRaw(sender, withTag(typed, message(key, replacements)));
    }

    @Override
    public void sendComponent(CommandSender sender, Component component) {
        if (sender != null && component != null) {
            sender.sendMessage(component);
        }
    }

    @Override
    public String message(String key) {
        return message(key, Map.of());
    }

    @Override
    public String message(String key, Map<String, ?> replacements) {
        String raw = resolveText(key, key);
        Map<String, Object> merged = new LinkedHashMap<>();
        merged.put("prefix", prefix());
        if (replacements != null) {
            merged.putAll(replacements);
        }
        return Texts.formatTemplate(raw, merged);
    }

    private String prefix() {
        String prefix = resolveText("general.prefix", null);
        if (Texts.isBlank(prefix)) {
            prefix = resolveText("prefix", "<gray>[ <gradient:#A855F7:#F472B6>EmakiLevel</gradient> ]</gray>");
        }
        return Texts.toStringSafe(prefix);
    }

    private String logPrefix() {
        String prefix = MiniMessages.plainText(prefix());
        return prefix.endsWith(" ") ? prefix : prefix + " ";
    }

    private String withPrefix(String text) {
        String prefix = prefix();
        return prefix + (prefix.endsWith(" ") ? "" : " ") + Texts.toStringSafe(text);
    }

    private String resolveText(String key, String fallback) {
        String local = nestedString(messages, key);
        if (local != null) {
            return local;
        }
        String bundled = nestedString(fallbackMessages, key);
        return bundled == null ? fallback : bundled;
    }

    private String nestedString(YamlSection section, String key) {
        if (section == null || Texts.isBlank(key)) {
            return null;
        }
        String direct = section.getString(key, null);
        if (direct != null) {
            return direct;
        }
        String[] parts = key.split("\\.");
        YamlSection current = section;
        for (int index = 0; index < parts.length; index++) {
            String part = parts[index];
            if (Texts.isBlank(part)) {
                return null;
            }
            if (index == parts.length - 1) {
                return current.getString(part, null);
            }
            Object nested = current.get(part);
            if (nested instanceof YamlSection nestedSection) {
                current = nestedSection;
            } else {
                return null;
            }
        }
        return null;
    }

    public void send(CommandSender sender, String key) {
        send(sender, key, Map.of());
    }

    public void send(CommandSender sender, String key, Map<String, ?> replacements) {
        sendRaw(sender, message(key, replacements));
    }

    public void sendRaw(CommandSender sender, String text) {
        if (sender == null || Texts.isBlank(text)) {
            return;
        }
        sender.sendMessage(MiniMessages.parse(text));
    }

    @Override
    public void info(Object tag, String key) {
        info(tag instanceof LogTagType value ? value : null, key, Map.of());
    }

    @Override
    public void info(Object tag, String key, Map<String, ?> replacements) {
        info(tag instanceof LogTagType value ? value : null, key, replacements);
    }

    public void info(LogTagType tag, String key) {
        info(tag, key, Map.of());
    }

    public void info(LogTagType tag, String key, Map<String, ?> replacements) {
        sendConsole(Level.INFO, withTag(tag, message(key, replacements)));
    }

    @Override
    public void warning(Object tag, String key) {
        warning(tag instanceof LogTagType value ? value : null, key, Map.of());
    }

    @Override
    public void warning(Object tag, String key, Map<String, ?> replacements) {
        warning(tag instanceof LogTagType value ? value : null, key, replacements);
    }

    public void warning(LogTagType tag, String key) {
        warning(tag, key, Map.of());
    }

    public void warning(LogTagType tag, String key, Map<String, ?> replacements) {
        sendConsole(Level.WARNING, withTag(tag, message(key, replacements)));
    }

    @Override
    public void severe(Object tag, String key) {
        severe(tag instanceof LogTagType value ? value : null, key, Map.of());
    }

    @Override
    public void severe(Object tag, String key, Map<String, ?> replacements) {
        severe(tag instanceof LogTagType value ? value : null, key, replacements);
    }

    public void severe(LogTagType tag, String key) {
        severe(tag, key, Map.of());
    }

    public void severe(LogTagType tag, String key, Map<String, ?> replacements) {
        sendConsole(Level.SEVERE, withTag(tag, message(key, replacements)));
    }

    private String withTag(LogTagType tag, String text) {
        return tag == null ? text : LogTags.head(plugin.getName(), tag.key()) + " " + text;
    }

    private void sendConsole(Level level, String text) {
        if (Texts.isBlank(text)) {
            return;
        }
        var component = MiniMessages.parse(withPrefix(text));
        if (level.intValue() >= Level.SEVERE.intValue()) {
            plugin.getComponentLogger().error(component);
        } else if (level.intValue() >= Level.WARNING.intValue()) {
            plugin.getComponentLogger().warn(component);
        } else {
            plugin.getComponentLogger().info(component);
        }
    }

    public String language() {
        return language;
    }
}
