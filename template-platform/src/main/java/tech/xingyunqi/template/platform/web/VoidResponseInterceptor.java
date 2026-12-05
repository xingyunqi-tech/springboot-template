package tech.xingyunqi.template.platform.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;
import tools.jackson.databind.json.JsonMapper;

/** 根包下返回 {@code void} 的 handler 输出 {@code data: null} 信封，状态码取 {@code @ResponseStatus}。 */
public final class VoidResponseInterceptor implements HandlerInterceptor {

    private final JsonMapper json;

    public VoidResponseInterceptor(JsonMapper json) {
        this.json = json;
    }

    @Override
    public void postHandle(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler,
            @Nullable ModelAndView modelAndView)
            throws Exception {
        if (!(handler instanceof HandlerMethod method)
                || !PlatformWeb.inBasePackage(method.getBeanType())
                || method.getReturnType().getParameterType() != void.class
                || ApiResponseAdvice.isRaw(method.getReturnType())
                || response.isCommitted()
                || response.getContentType() != null) {
            return;
        }
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        json.writeValue(response.getOutputStream(), ApiResponse.ok(null));
    }
}
