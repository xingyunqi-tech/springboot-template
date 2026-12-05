package tech.xingyunqi.template.platform.web;

import org.jspecify.annotations.Nullable;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.AbstractJacksonHttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import tools.jackson.databind.json.JsonMapper;

/** 根包下 controller 的 JSON 与 {@code String} 响应包成约定 §2.1 信封；{@link RawResponse} 与错误响应除外。 */
@RestControllerAdvice(basePackages = PlatformWeb.BASE_PACKAGE)
public class ApiResponseAdvice implements ResponseBodyAdvice<Object> {

    private final JsonMapper json;

    public ApiResponseAdvice(JsonMapper json) {
        this.json = json;
    }

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return (AbstractJacksonHttpMessageConverter.class.isAssignableFrom(converterType)
                        || StringHttpMessageConverter.class.isAssignableFrom(converterType))
                && !isRaw(returnType);
    }

    static boolean isRaw(MethodParameter returnType) {
        return returnType.hasMethodAnnotation(RawResponse.class)
                || returnType.getContainingClass().isAnnotationPresent(RawResponse.class);
    }

    @Override
    public @Nullable Object beforeBodyWrite(
            @Nullable Object body,
            MethodParameter returnType,
            MediaType contentType,
            Class<? extends HttpMessageConverter<?>> converterType,
            ServerHttpRequest request,
            ServerHttpResponse response) {
        if (body instanceof ApiResponse<?> || body instanceof ApiErrorBody) {
            return body;
        }
        if (StringHttpMessageConverter.class.isAssignableFrom(converterType)) {
            response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
            return json.writeValueAsString(ApiResponse.ok(body));
        }
        return ApiResponse.ok(body);
    }
}
