package tech.xingyunqi.template.platform.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** 约定 §2.3 校验错误响应，仅用于文档。 */
@Schema(name = "ValidationErrorResponse")
public record ValidationErrorBody(int code, String message, String errorKey, Data data, String requestId) {

    @Schema(name = "ValidationErrors")
    public record Data(List<Item> errors) {}

    @Schema(name = "ValidationError")
    public record Item(
            String field,
            String rule,
            String message,

            @Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED) @Nullable
            Map<String, Object> params) {}
}
