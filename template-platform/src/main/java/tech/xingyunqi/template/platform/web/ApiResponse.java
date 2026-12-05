package tech.xingyunqi.template.platform.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/** 约定 §2.1 成功信封。 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ApiResponse<T>(
        int code, String message, @Nullable T data) {

    public static final int OK_CODE = 0;
    public static final String OK_MESSAGE = "ok";

    public static <T> ApiResponse<T> ok(@Nullable T data) {
        return new ApiResponse<>(OK_CODE, OK_MESSAGE, data);
    }
}
