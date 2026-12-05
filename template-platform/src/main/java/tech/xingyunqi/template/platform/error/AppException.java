package tech.xingyunqi.template.platform.error;

import org.jspecify.annotations.Nullable;

/** 按 {@link ErrorCode} 输出的业务错误；{@code data} 原样写入响应，{@code retryAfterSeconds} 写入 {@code Retry-After}。 */
public class AppException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final ErrorCode errorCode;
    private final transient @Nullable Object data;
    private final @Nullable Long retryAfterSeconds;

    public AppException(ErrorCode errorCode) {
        this(errorCode, null, null);
    }

    public AppException(ErrorCode errorCode, @Nullable Object data) {
        this(errorCode, data, null);
    }

    public AppException(ErrorCode errorCode, @Nullable Object data, @Nullable Long retryAfterSeconds) {
        super(errorCode.key());
        this.errorCode = errorCode;
        this.data = data;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public static AppException retryAfter(ErrorCode errorCode, long seconds) {
        return new AppException(errorCode, null, Math.max(1, seconds));
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    public @Nullable Object data() {
        return data;
    }

    public @Nullable Long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
