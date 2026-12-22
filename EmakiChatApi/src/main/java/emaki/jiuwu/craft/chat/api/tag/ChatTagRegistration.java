package emaki.jiuwu.craft.chat.api.tag;

import org.jetbrains.annotations.NotNull;

/** A closeable owner-scoped registration in the EmakiChat tag registry. */
public interface ChatTagRegistration extends AutoCloseable {
    @NotNull String tag();

    @Override
    void close();
}
