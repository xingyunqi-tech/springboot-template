package tech.xingyunqi.template.audit.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import tech.xingyunqi.template.audit.AuditService;
import tech.xingyunqi.template.audit.Audited;
import tech.xingyunqi.template.platform.idempotency.IdempotencyInterceptor;
import tech.xingyunqi.template.platform.ratelimit.ClientIps;
import tech.xingyunqi.template.platform.security.AuthenticatedUser;
import tech.xingyunqi.template.platform.security.CurrentUser;
import tech.xingyunqi.template.platform.web.RequestIds;

/** {@link Audited} handler 成功响应后写审计日志；幂等重放的响应不写。 */
class AuditInterceptor implements HandlerInterceptor {

    private static final Logger LOG = LoggerFactory.getLogger(AuditInterceptor.class);

    private final AuditService audit;
    private final ClientIps clientIps;

    AuditInterceptor(AuditService audit, ClientIps clientIps) {
        this.audit = audit;
        this.clientIps = clientIps;
    }

    @Override
    public void afterCompletion(
            HttpServletRequest request, HttpServletResponse response, Object handler, @Nullable Exception error) {
        if (!(handler instanceof HandlerMethod method)
                || error != null
                || response.getStatus() >= 300
                || request.getAttribute(IdempotencyInterceptor.REPLAYED) != null) {
            return;
        }
        Audited audited = method.getMethodAnnotation(Audited.class);
        if (audited == null) {
            return;
        }
        try {
            audit.record(
                    CurrentUser.optional().map(AuthenticatedUser::id).orElse(null),
                    audited.action(),
                    audited.resourceType(),
                    resourceId(request),
                    RequestIds.current(request),
                    clientIps.resolve(request));
        } catch (RuntimeException e) {
            LOG.error("Writing audit log {} failed", audited.action(), e);
        }
    }

    private static @Nullable String resourceId(HttpServletRequest request) {
        if (request.getAttribute(AuditResource.ATTRIBUTE) instanceof String id) {
            return id;
        }
        if (request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) instanceof Map<?, ?> variables
                && variables.get("id") instanceof String id) {
            return id;
        }
        return null;
    }
}
