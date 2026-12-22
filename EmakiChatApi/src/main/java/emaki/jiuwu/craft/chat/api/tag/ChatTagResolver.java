package emaki.jiuwu.craft.chat.api.tag;

import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.Nullable;

@FunctionalInterface
public interface ChatTagResolver {
    /** Resolves the tag to the component inserted into a chat message. */
    @Nullable Component resolve(ChatTagContext context);
}
