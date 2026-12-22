package emaki.jiuwu.craft.chat.api.tag;

import java.util.Objects;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/** Context supplied to a registered EmakiChat tag resolver. */
public record ChatTagContext(@NotNull Player sender, @NotNull String tag) {
    public ChatTagContext {
        Objects.requireNonNull(sender, "sender");
        tag = tag == null ? "" : tag;
    }
}
