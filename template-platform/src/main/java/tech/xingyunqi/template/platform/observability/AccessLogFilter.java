package tech.xingyunqi.template.platform.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;
import tech.xingyunqi.template.platform.security.CurrentUser;

/** 约定 §8 访问日志：{@code method}、{@code route}（匹配的路由模板）、{@code status}、{@code duration_ms}、{@code user_id}。 */
public final class AccessLogFilter extends OncePerRequestFilter {

    private static final Logger LOG = LoggerFactory.getLogger("access");

    private final Clock clock;

    public AccessLogFilter(Clock clock) {
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long start = clock.millis();
        try {
            chain.doFilter(request, response);
        } finally {
            Object userId = request.getAttribute(CurrentUser.USER_ID_ATTRIBUTE);
            Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
            LOG.atInfo()
                    .addKeyValue("method", request.getMethod())
                    .addKeyValue("route", pattern == null ? null : pattern.toString())
                    .addKeyValue("status", response.getStatus())
                    .addKeyValue("duration_ms", clock.millis() - start)
                    .addKeyValue("user_id", userId)
                    .log("{} {} {}", request.getMethod(), pattern == null ? "-" : pattern, response.getStatus());
        }
    }
}
