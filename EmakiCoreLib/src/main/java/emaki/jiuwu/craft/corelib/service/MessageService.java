package emaki.jiuwu.craft.corelib.service;
import emaki.jiuwu.craft.corelib.api.service.AbstractMessageService;

import emaki.jiuwu.craft.corelib.api.action.pipeline.compile.CompileDiagnostic;

import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;

import emaki.jiuwu.craft.corelib.EmakiCoreLibPlugin;
import emaki.jiuwu.craft.corelib.api.language.LanguageAccess;
import emaki.jiuwu.craft.corelib.api.text.MessageAccess;
import emaki.jiuwu.craft.corelib.api.log.LogTag;
import emaki.jiuwu.craft.corelib.api.log.LogTagType;
import emaki.jiuwu.craft.corelib.api.log.PendingStartupLogs;
import emaki.jiuwu.craft.corelib.api.text.Texts;
import org.bukkit.plugin.java.JavaPlugin;

public final class MessageService extends AbstractMessageService implements MessageAccess {

    private static LogTagType tag(Object value) {
        if (value instanceof LogTagType typed) {
            return typed;
        }
        if (value instanceof emaki.jiuwu.craft.corelib.api.log.LogTagType apiTag) {
            for (LogTag candidate : LogTag.values()) {
                if (candidate.key().equals(apiTag.key())) {
                    return candidate;
                }
            }
        }
        return null;
    }

    @Override public void info(Object tag, String key) { super.info(tag(tag), key); }
    @Override public void info(Object tag, String key, java.util.Map<String, ?> replacements) { super.info(tag(tag), key, replacements); }
    @Override public void warning(Object tag, String key) { super.warning(tag(tag), key); }
    @Override public void warning(Object tag, String key, java.util.Map<String, ?> replacements) { super.warning(tag(tag), key, replacements); }
    @Override public void severe(Object tag, String key) { super.severe(tag(tag), key); }
    @Override public void severe(Object tag, String key, java.util.Map<String, ?> replacements) { super.severe(tag(tag), key, replacements); }
    @Override public void send(org.bukkit.command.CommandSender sender, Object tag, String key) { super.send(sender, tag(tag), key); }
    @Override public void send(org.bukkit.command.CommandSender sender, Object tag, String key, java.util.Map<String, ?> replacements) { super.send(sender, tag(tag), key, replacements); }
    @Override public String renderDiagnostic(Object diagnostic) { return diagnostic instanceof emaki.jiuwu.craft.corelib.api.action.pipeline.compile.CompileDiagnostic typed ? super.renderDiagnostic(typed) : String.valueOf(diagnostic); }
    @Override public String renderFirstDiagnosticText(java.util.List<?> diagnostics) {
        if (diagnostics == null) return "";
        java.util.List<emaki.jiuwu.craft.corelib.api.action.pipeline.compile.CompileDiagnostic> typed = diagnostics.stream().filter(emaki.jiuwu.craft.corelib.api.action.pipeline.compile.CompileDiagnostic.class::isInstance).map(emaki.jiuwu.craft.corelib.api.action.pipeline.compile.CompileDiagnostic.class::cast).toList();
        return super.renderFirstDiagnostic(typed);
    }

    private static final String DEFAULT_PREFIX = "<gray>[ <gradient:#FF80FF:#00FFFF>EmakiCoreLib</gradient> ]</gray>";

    public MessageService(EmakiCoreLibPlugin plugin, LanguageAccess languageLoader) {
        this(plugin, languageLoader, DEFAULT_PREFIX, true);
    }

    public MessageService(JavaPlugin plugin, LanguageAccess languageLoader, String defaultPrefix) {
        this(plugin, languageLoader, defaultPrefix, false);
    }

    public MessageService(JavaPlugin plugin,
            LanguageAccess languageLoader,
            String defaultPrefix,
            boolean includePrefixInLogs) {
        this(
                plugin,
                defaultPrefix,
                languageLoader == null ? null : languageLoader::getMessage,
                languageLoader == null ? null : languageLoader::getMessage,
                includePrefixInLogs
        );
    }

    public MessageService(JavaPlugin plugin,
            String defaultPrefix,
            Function<String, String> messageResolver,
            BiFunction<String, Map<String, ?>, String> replacementResolver,
            boolean includePrefixInLogs) {
        super(
                plugin,
                defaultPrefix,
                messageResolver == null ? key -> key : messageResolver,
                replacementResolver == null
                        ? (key, replacements) -> Texts.formatTemplate(messageResolver == null ? key : messageResolver.apply(key), replacements)
                        : replacementResolver,
                includePrefixInLogs
        );
        PendingStartupLogs.flush(plugin.getName(), this);
    }
}
