package emaki.jiuwu.craft.chat.api.tag;

import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

/** Owner-scoped dynamic tags used by EmakiChat final message rendering. */
public interface ChatTagService {
    @NotNull ChatTagRegistration register(@NotNull Plugin owner, @NotNull String tag,
            @NotNull ChatTagResolver resolver);

    void clearOwner(@NotNull Plugin owner);

    /** Renders a channel template, replacing %player% and %message% safely. */
    @NotNull Component render(@NotNull Player sender, @NotNull String template, @NotNull String message);
}
