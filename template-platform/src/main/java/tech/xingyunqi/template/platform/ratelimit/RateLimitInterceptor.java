package tech.xingyunqi.template.platform.ratelimit;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Optional;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import tech.xingyunqi.template.platform.security.AuthenticatedUser;
import tech.xingyunqi.template.platform.security.CurrentUser;
import tech.xingyunqi.template.platform.web.PlatformWeb;

/** 根包下的 handler 先按 {@code {service}-default} 计数，再按 {@link RateLimit} 声明计数。 */
public final class RateLimitInterceptor implements HandlerInterceptor {

    private final RateLimits limits;
    private final RateLimitRules rules;
    private final ClientIps clientIps;

    public RateLimitInterceptor(RateLimits limits, RateLimitRules rules, ClientIps clientIps) {
        this.limits = limits;
        this.rules = rules;
        this.clientIps = clientIps;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method) || !PlatformWeb.inBasePackage(method.getBeanType())) {
            return true;
        }
        limits.hit(rules.defaultRule(), subject(request, RateLimit.Subject.USER_OR_IP));
        for (RateLimit limit :
                AnnotatedElementUtils.findMergedRepeatableAnnotations(method.getMethod(), RateLimit.class)) {
            limits.hit(rules.get(limit.rule()), subject(request, limit.subject()));
        }
        return true;
    }

    String subject(HttpServletRequest request, RateLimit.Subject subject) {
        Optional<AuthenticatedUser> user = CurrentUser.optional();
        return switch (subject) {
            case IP -> ClientIps.subject(clientIps.resolve(request));
            case USER -> Subjects.user(CurrentUser.require().id());
            case USER_OR_IP ->
                user.map(u -> Subjects.user(u.id())).orElseGet(() -> ClientIps.subject(clientIps.resolve(request)));
        };
    }
}
