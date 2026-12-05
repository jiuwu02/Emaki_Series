package emaki.jiuwu.craft.chat.api.result;

/**
 * EmakiChat API 统一错误码
 *
 * <p>所有 API 返回的 {@link Result} 均携带本枚举; 成功时为 {@link #OK}. 调用方可按错误码
 * 分支处理而无须解析错误文本. 错误码语义对齐 REST 响应惯例 (参数错误/未找到/冲突等)</p>
 */
public enum ApiErrorCode {

    /** 成功 (HTTP 200 语义). */
    OK,

    /** 参数非法 (缺失/格式错误/越界, HTTP 400 语义). */
    INVALID_ARGUMENT,

    /** 目标资源不存在 (会话/消息/订阅句柄, HTTP 404 语义). */
    NOT_FOUND,

    /** 资源已存在 (重复订阅/重复任务, HTTP 409 语义). */
    ALREADY_EXISTS,

    /** 无权执行 (HTTP 403 语义). */
    NO_PERMISSION,

    /** 状态冲突 (会话已释放/句柄已取消, HTTP 409 语义). */
    CONFLICT,

    /** 消息队列已满 (HTTP 429 语义). */
    QUEUE_FULL,

    /** 内部错误 (HTTP 500 语义), 细节见 {@code Result#message()}. */
    INTERNAL
}
