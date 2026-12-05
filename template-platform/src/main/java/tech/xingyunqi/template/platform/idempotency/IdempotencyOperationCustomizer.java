package tech.xingyunqi.template.platform.idempotency;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.web.method.HandlerMethod;

/** 为 {@link Idempotent} 接口在文档中声明可选的 {@code Idempotency-Key} 请求头。 */
public final class IdempotencyOperationCustomizer implements OperationCustomizer {

    @Override
    public Operation customize(Operation operation, HandlerMethod handler) {
        if (handler.hasMethodAnnotation(Idempotent.class)) {
            operation.addParametersItem(new HeaderParameter()
                    .name(IdempotencyFilter.HEADER)
                    .required(false)
                    .description("Replays the first 2xx / 4xx response for 24 hours")
                    .schema(new StringSchema().maxLength(IdempotencyInterceptor.MAX_KEY_LENGTH)));
        }
        return operation;
    }
}
