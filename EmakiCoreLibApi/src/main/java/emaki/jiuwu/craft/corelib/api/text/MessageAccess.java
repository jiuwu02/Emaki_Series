package emaki.jiuwu.craft.corelib.api.text;

import java.util.List;
import java.util.Map;

import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.Nullable;

/** Public message rendering, logging and delivery contract for modules. */
public interface MessageAccess {
    String message(String key);
    String message(String key, @Nullable Map<String, ?> replacements);
    String messageOrFallback(String key, String fallback);
    String messageOrFallback(String key, @Nullable Map<String, ?> replacements, String fallback);
    String renderDiagnostic(Object diagnostic);
    String renderDiagnostic(String reasonKey, @Nullable Map<String, ?> args);
    String renderFirstDiagnosticText(@Nullable List<?> diagnostics);
    net.kyori.adventure.text.Component render(String text);
    void info(@Nullable Object tag, String key);
    void info(@Nullable Object tag, String key, @Nullable Map<String, ?> replacements);
    void warning(@Nullable Object tag, String key);
    void warning(@Nullable Object tag, String key, @Nullable Map<String, ?> replacements);
    void severe(@Nullable Object tag, String key);
    void severe(@Nullable Object tag, String key, @Nullable Map<String, ?> replacements);
    void send(@Nullable CommandSender sender, @Nullable Object tag, String key);
    void send(@Nullable CommandSender sender, @Nullable Object tag, String key, @Nullable Map<String, ?> replacements);
    void send(@Nullable CommandSender sender, String key);
    void send(@Nullable CommandSender sender, String key, @Nullable Map<String, ?> replacements);
    void sendRaw(@Nullable CommandSender sender, String text);
    void sendComponent(@Nullable CommandSender sender, @Nullable net.kyori.adventure.text.Component component);
}
