package emaki.jiuwu.craft.chat.api.result;

/**
 * EmakiChat API 统一响应结构 (所有接口的返回值)。
 *
 * <p>成功时 {@code error} 为 {@link ApiErrorCode#OK} 且 {@code value} 携带结果
 * (无返回值的操作为 {@code null}); 失败时 {@code value} 为 {@code null}, {@code error}
 * 给出可分支的错误码, {@code message} 给出人类可读细节。接口不抛业务异常
 * (仅参数为 {@code null} 等编程错误时可能抛 {@link IllegalArgumentException})。</p>
 *
 * <p><strong>调用示例:</strong></p>
 * <pre>{@code
 * Result<ChatSessionView> result = EmakiChatApi.sessions().session("global");
 * if (result.success()) {
 *     Bukkit.getLogger().info("频道在线接收者: " + result.value().receivers());
 * } else if (result.error() == ApiErrorCode.NOT_FOUND) {
 *     // 频道不存在, 建频道后再试
 * } else {
 *     Bukkit.getLogger().warning("查询失败: " + result.message());
 * }
 * }</pre>
 *
 * @param <T> 成功值类型
 * @param success 是否成功 (等价于 {@code error == OK})
 * @param value   成功值; 失败或无值操作时为 {@code null}
 * @param error   错误码; 成功时为 {@link ApiErrorCode#OK}
 * @param message 人类可读的错误细节; 成功时为空串
 */
public record Result<T>(boolean success, T value, ApiErrorCode error, String message) {

    public Result {
        error = error == null ? ApiErrorCode.INTERNAL : error;
        message = message == null ? "" : message;
        success = error == ApiErrorCode.OK;
    }

    /**
     * 构造成功响应。
     *
     * @param value 成功值; 无值操作传 {@code null}
     * @return 成功结果
     */
    public static <T> Result<T> ok(T value) {
        return new Result<>(true, value, ApiErrorCode.OK, "");
    }

    /**
     * 构造失败响应。
     *
     * @param error   错误码 (不得为 {@code OK})
     * @param message 错误细节
     * @return 失败结果
     */
    public static <T> Result<T> fail(ApiErrorCode error, String message) {
        if (error == ApiErrorCode.OK) {
            throw new IllegalArgumentException("失败响应不得使用 OK 错误码");
        }
        return new Result<>(false, null, error, message);
    }

    /** {@return 失败时的错误码便捷访问; 成功时返回 {@code null}} */
    public ApiErrorCode errorOrNull() {
        return success ? null : error;
    }
}
