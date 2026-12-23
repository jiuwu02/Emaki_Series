package emaki.jiuwu.craft.corelib.api.script.bridge;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public record PayloadResult<T>(@Nullable T value, @Nullable String error) {

    public static <T> @NotNull PayloadResult<T> ok(@NotNull T value) {
        return new PayloadResult<>(value, null);
    }

    public static <T> @NotNull PayloadResult<T> fail(@NotNull String error) {
        return new PayloadResult<>(null, error);
    }

    public boolean failed() {
        return error != null;
    }
}