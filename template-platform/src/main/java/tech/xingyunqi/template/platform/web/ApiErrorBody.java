package tech.xingyunqi.template.platform.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** 约定 §2.2 错误响应。 */
@Schema(name = "ErrorResponse")
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ApiErrorBody(
        int code,
        String message,
        String errorKey,

        @Schema(
                nullable = true,
                types = {"object", "null"})
        @Nullable
        Object data,

        String requestId) {}
