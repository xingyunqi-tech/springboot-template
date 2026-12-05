package tech.xingyunqi.template.platform.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;

/** 执行 {@link RequireRecentLogin} 与 {@link RequireVerifiedEmail}；未认证的请求交给方法安全返回 401。 */
public final class AuthRequirementsInterceptor implements HandlerInterceptor {

    public static final Duration RECENT_LOGIN = Duration.ofMinutes(10);

    private final Clock clock;

    public AuthRequirementsInterceptor(Clock clock) {
        this.clock = clock;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Optional<AuthenticatedUser> user = CurrentUser.optional();
        if (!(handler instanceof HandlerMethod method)) {
            user.ifPresent(u -> request.setAttribute(CurrentUser.USER_ID_ATTRIBUTE, u.id().toString()));
            return true;
        }
        if (user.isEmpty()) {
            return true;
        }
        request.setAttribute(CurrentUser.USER_ID_ATTRIBUTE, user.get().id().toString());
        if (requires(method, RequireVerifiedEmail.class) && !user.get().emailVerified()) {
            throw new AppException(ErrorCode.AUTH_EMAIL_NOT_VERIFIED);
        }
        if (requires(method, RequireRecentLogin.class)
                && user.get().authTime().plus(RECENT_LOGIN).isBefore(clock.instant())) {
            throw new AppException(ErrorCode.AUTH_REAUTH_REQUIRED);
        }
        return true;
    }

    private static boolean requires(HandlerMethod method, Class<? extends java.lang.annotation.Annotation> type) {
        return AnnotatedElementUtils.hasAnnotation(method.getMethod(), type)
                || AnnotatedElementUtils.hasAnnotation(method.getBeanType(), type);
    }
}
