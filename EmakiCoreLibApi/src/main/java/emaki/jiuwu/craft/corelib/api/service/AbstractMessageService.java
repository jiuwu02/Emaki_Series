package emaki.jiuwu.craft.corelib.api.service;

import emaki.jiuwu.craft.corelib.api.service.DiagnosticMessageRegistry;

import java.util.Objects;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.logging.Level;

import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

import emaki.jiuwu.craft.corelib.api.action.pipeline.compile.CompileDiagnostic;
import emaki.jiuwu.craft.corelib.api.action.pipeline.compile.DiagnosticRenderer;
import emaki.jiuwu.craft.corelib.api.log.EmakiLog;
import emaki.jiuwu.craft.corelib.api.log.LogTagType;
import emaki.jiuwu.craft.corelib.api.log.LogTags;
import emaki.jiuwu.craft.corelib.api.text.LogMessages;
import emaki.jiuwu.craft.corelib.api.text.MiniMessages;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import net.kyori.adventure.text.Component;

public class AbstractMessageService implements LogMessages, emaki.jiuwu.craft.corelib.api.text.MessageAccess {

    private final JavaPlugin plugin;
    private final String defaultPrefix;
    private final Function<String, String> messageResolver;
    private final BiFunction<String, Map<String, ?>, String> replacementResolver;
    private final boolean includePrefixInLogs;

    private final DiagnosticRenderer diagnosticRenderer = new DiagnosticRenderer(this::messageOrFallback);

    protected AbstractMessageService(JavaPlugin plugin, String defaultPrefix) {
        this(plugin, defaultPrefix, null, null, false);
    }

    public AbstractMessageService(JavaPlugin plugin,
            String defaultPrefix,
            Function<String, String> messageResolver,
            BiFunction<String, Map<String, ?>, String> replacementResolver) {
        this(plugin, defaultPrefix, messageResolver, replacementResolver, false);
    }

    public AbstractMessageService(JavaPlugin plugin,
            String defaultPrefix,
            Function<String, String> messageResolver,
            BiFunction<String, Map<String, ?>, String> replacementResolver,
            boolean includePrefixInLogs) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.defaultPrefix = Texts.toStringSafe(defaultPrefix);
        this.messageResolver = messageResolver;
        this.replacementResolver = replacementResolver;
        this.includePrefixInLogs = includePrefixInLogs;
        EmakiLog.registerPrefix(plugin.getName(), this::logPrefix);
        LogTags.register(plugin.getName(), this::resolveMessage);
    }

    @Override
    public final String message(String key) {
        return resolveMessage(key);
    }

    @Override
    public final String message(String key, Map<String, ?> replacements) {
        return resolveMessage(key, replacements == null ? Map.of() : replacements);
    }

    public final String messageOrFallback(String key, String fallback) {
        if (Texts.isBlank(key)) {
            return fallback;
        }
        String value = message(key);
        return Texts.isBlank(value) || key.equals(value) ? fallback : value;
    }

    public final String messageOrFallback(String key, Map<String, ?> replacements, String fallback) {
        if (Texts.isBlank(key)) {
            return fallback;
        }
        String value = message(key, replacements == null ? Map.of() : replacements);
        return Texts.isBlank(value) || key.equals(value) ? fallback : value;
    }

    public final String renderDiagnostic(CompileDiagnostic diagnostic) {
        return diagnosticRenderer.render(diagnostic);
    }

    public final String renderDiagnostic(String reasonKey, Map<String, ?> args) {
        return diagnosticRenderer.render(reasonKey, args);
    }

    public final String renderFirstDiagnostic(List<CompileDiagnostic> diagnostics) {
        return diagnosticRenderer.renderFirst(diagnostics);
    }

    public Component render(String text) {
        return MiniMessages.parse(text);
    }

    @Override
    public final void info(LogTagType tag, String key) {
        info(tag, key, Map.of());
    }

    @Override
    public final void info(LogTagType tag, String key, Map<String, ?> replacements) {
        log(Level.INFO, withTag(tag, message(key, replacements)));
    }

    @Override
    public final void warning(LogTagType tag, String key) {
        warning(tag, key, Map.of());
    }

    @Override
    public final void warning(LogTagType tag, String key, Map<String, ?> replacements) {
        log(Level.WARNING, withTag(tag, message(key, replacements)));
    }

    @Override
    public final void severe(LogTagType tag, String key) {
        severe(tag, key, Map.of());
    }

    @Override
    public final void severe(LogTagType tag, String key, Map<String, ?> replacements) {
        log(Level.SEVERE, withTag(tag, message(key, replacements)));
    }

    private String withTag(LogTagType tag, String text) {
        return tag == null ? text : LogTags.head(plugin.getName(), tag.key()) + " " + text;
    }

    public void send(CommandSender sender, LogTagType tag, String key) {
        send(sender, tag, key, Map.of());
    }

    public void send(CommandSender sender, LogTagType tag, String key, Map<String, ?> replacements) {
        String text = message(key, replacements == null ? Map.of() : replacements);
        sendRaw(sender, tag == null ? text : LogTags.head(plugin.getName(), tag.key()) + " " + text);
    }

    public void send(CommandSender sender, String key) {
        send(sender, key, Map.of());
    }

    public void send(CommandSender sender, String key, Map<String, ?> replacements) {
        sendRaw(sender, message(key, replacements == null ? Map.of() : replacements));
    }

    @Override public String renderDiagnostic(Object diagnostic) {
        if (diagnostic instanceof CompileDiagnostic typed) {
            return renderDiagnostic(typed);
        }
        return diagnostic == null ? "" : String.valueOf(diagnostic);
    }

    public void info(Object tag, String key) { info(tag instanceof LogTagType typed ? typed : null, key); }

    public void info(Object tag, String key, Map<String, ?> replacements) { info(tag instanceof LogTagType typed ? typed : null, key, replacements); }

    public void warning(Object tag, String key) { warning(tag instanceof LogTagType typed ? typed : null, key); }

    public void warning(Object tag, String key, Map<String, ?> replacements) { warning(tag instanceof LogTagType typed ? typed : null, key, replacements); }

    public void severe(Object tag, String key) { severe(tag instanceof LogTagType typed ? typed : null, key); }

    public void severe(Object tag, String key, Map<String, ?> replacements) { severe(tag instanceof LogTagType typed ? typed : null, key, replacements); }

    public void send(CommandSender sender, Object tag, String key) {
        send(sender, key);
    }

    public void send(CommandSender sender, Object tag, String key, Map<String, ?> replacements) {
        send(sender, key, replacements);
    }

    public void sendRaw(CommandSender sender, String text) {
        sendPrefixed(sender, text);
    }

    public void sendComponent(CommandSender sender, Component component) {
        if (sender == null || component == null) {
            return;
        }
        sender.sendMessage(component);
    }

    protected String resolveMessage(String key) {
        String value = messageResolver == null ? key : messageResolver.apply(key);
        return withContributed(key, Map.of(), value);
    }

    protected String resolveMessage(String key, Map<String, ?> replacements) {
        if (replacementResolver != null) {
            return withContributed(key, replacements, replacementResolver.apply(key, replacements));
        }
        return Texts.formatTemplate(resolveMessage(key), replacements);
    }

    private static String withContributed(String key, Map<String, ?> replacements, String value) {
        if (!Texts.isBlank(value) && !key.equals(value)) {
            return value;
        }
        String contributed = DiagnosticMessageRegistry.shared().resolve(key, replacements);
        return Texts.isBlank(contributed) || key.equals(contributed) ? value : contributed;
    }

    protected boolean includePrefixInLogs() {
        return includePrefixInLogs;
    }

    protected final JavaPlugin plugin() {
        return plugin;
    }

    protected final void sendPrefixed(CommandSender sender, String text) {
        if (sender == null || Texts.isBlank(text)) {
            return;
        }
        sender.sendMessage(render(withPrefix(text)));
    }

    private String prefixSource() {
        String prefix = message("general.prefix");
        if (Texts.isBlank(prefix) || "general.prefix".equals(prefix)) {
            prefix = defaultPrefix;
        }
        return Texts.toStringSafe(prefix);
    }

    protected final String withPrefix(String text) {
        String prefix = prefixSource();
        String normalizedText = Texts.toStringSafe(text);
        return prefix + (prefix.endsWith(" ") ? "" : " ") + normalizedText;
    }

    private String logPrefix() {
        String prefix = MiniMessages.plainText(prefixSource());
        return prefix.endsWith(" ") ? prefix : prefix + " ";
    }

    private void log(Level level, String text) {
        if (Texts.isBlank(text)) {
            return;
        }
        if (!includePrefixInLogs()) {
            plugin.getLogger().log(level, MiniMessages.plain(render(text)));
            return;
        }
        Component component = render(withPrefix(text));
        if (level.intValue() >= Level.SEVERE.intValue()) {
            plugin.getComponentLogger().error(component);
        } else if (level.intValue() >= Level.WARNING.intValue()) {
            plugin.getComponentLogger().warn(component);
        } else {
            plugin.getComponentLogger().info(component);
        }
    }

    @Override public String renderFirstDiagnosticText(java.util.List<?> diagnostics) {
        if (diagnostics == null) return "";
        java.util.List<emaki.jiuwu.craft.corelib.api.action.pipeline.compile.CompileDiagnostic> typed = diagnostics.stream().filter(emaki.jiuwu.craft.corelib.api.action.pipeline.compile.CompileDiagnostic.class::isInstance).map(emaki.jiuwu.craft.corelib.api.action.pipeline.compile.CompileDiagnostic.class::cast).toList();
        return renderFirstDiagnostic(typed);
    }
}
