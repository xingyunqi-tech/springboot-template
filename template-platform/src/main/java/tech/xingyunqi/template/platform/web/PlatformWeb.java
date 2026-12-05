package tech.xingyunqi.template.platform.web;

import org.springframework.core.Ordered;

/** 业务 controller 所在的根包、API 前缀（约定 §1）与平台过滤器、拦截器的顺序。 */
public final class PlatformWeb {

    public static final String BASE_PACKAGE = "tech.xingyunqi.template";
    public static final String API_PREFIX = "/api/v1";

    public static final int REQUEST_ID_FILTER_ORDER = Ordered.HIGHEST_PRECEDENCE;
    public static final int ACCESS_LOG_FILTER_ORDER = Ordered.HIGHEST_PRECEDENCE + 10;
    public static final int BODY_LIMIT_FILTER_ORDER = Ordered.HIGHEST_PRECEDENCE + 20;
    public static final int IDEMPOTENCY_FILTER_ORDER = -50;

    public static final int RATE_LIMIT_INTERCEPTOR_ORDER = 100;
    public static final int AUTH_REQUIREMENTS_INTERCEPTOR_ORDER = 200;
    public static final int VOID_RESPONSE_INTERCEPTOR_ORDER = 300;

    private PlatformWeb() {}

    public static boolean inBasePackage(Class<?> type) {
        return type.getName().startsWith(BASE_PACKAGE + ".");
    }
}
