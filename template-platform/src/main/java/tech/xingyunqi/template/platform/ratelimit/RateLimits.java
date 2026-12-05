package tech.xingyunqi.template.platform.ratelimit;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;

/**
 * 约定 §7：被拒绝时 429 {@code common.tooManyRequests} 只带 {@code Retry-After}；放行时写
 * {@code X-RateLimit-*}，多条规则取剩余最少的一条。存储出错时共享规则 503，私有规则放行。
 */
public final class RateLimits {

    public static final String LIMIT = "X-RateLimit-Limit";
    public static final String REMAINING = "X-RateLimit-Remaining";
    public static final String RESET = "X-RateLimit-Reset";

    private static final Logger LOG = LoggerFactory.getLogger(RateLimits.class);
    private static final String LOWEST = RateLimits.class.getName() + ".lowest";

    private final RateLimitStore store;
    private final boolean privateEnabled;
    private final @Nullable Counter storeErrors;

    public RateLimits(RateLimitStore store, boolean privateEnabled, @Nullable MeterRegistry meters) {
        this.store = store;
        this.privateEnabled = privateEnabled;
        this.storeErrors = meters == null
                ? null
                : Counter.builder("ratelimit.redis.errors").register(meters);
    }

    /** 计数一次；拒绝时抛 429。 */
    public Decision hit(RateLimitRule rule, String subject) {
        if (!active(rule)) {
            return Decision.unlimited(rule.burst());
        }
        Decision decision = guarded(rule, () -> store.consume(rule.key(subject), rule.intervalMillis(), rule.burst()));
        return enforce(decision);
    }

    /** 不计数；下一次会被拒绝时抛 429。用于只对失败计数的规则。 */
    public void ensureAllowed(RateLimitRule rule, String subject) {
        if (active(rule)) {
            enforce(guarded(rule, () -> store.peek(rule.key(subject), rule.intervalMillis(), rule.burst())));
        }
    }

    /** 记录一次失败，不抛 429。 */
    public void recordFailure(RateLimitRule rule, String subject) {
        if (active(rule)) {
            guarded(rule, () -> store.consume(rule.key(subject), rule.intervalMillis(), rule.burst()));
        }
    }

    public void clear(RateLimitRule rule, String subject) {
        if (active(rule)) {
            guarded(rule, () -> {
                store.reset(rule.key(subject));
                return Decision.unlimited(rule.burst());
            });
        }
    }

    private boolean active(RateLimitRule rule) {
        return rule.shared() || privateEnabled;
    }

    private Decision guarded(RateLimitRule rule, Supplier<Decision> action) {
        try {
            return action.get();
        } catch (RuntimeException e) {
            if (e instanceof AppException) {
                throw e;
            }
            if (storeErrors != null) {
                storeErrors.increment();
            }
            LOG.warn("Rate limit store unavailable for rule {}: {}", rule.name(), e.toString());
            if (rule.shared()) {
                throw AppException.retryAfter(ErrorCode.SERVICE_UNAVAILABLE, 1);
            }
            return Decision.unlimited(rule.burst());
        }
    }

    private Decision enforce(Decision decision) {
        HttpServletResponse response = currentResponse();
        if (!decision.allowed()) {
            if (response != null) {
                response.setHeader(LIMIT, null);
                response.setHeader(REMAINING, null);
                response.setHeader(RESET, null);
            }
            throw AppException.retryAfter(ErrorCode.TOO_MANY_REQUESTS, decision.retryAfterSeconds());
        }
        HttpServletRequest request = currentRequest();
        if (response != null && request != null && !response.isCommitted()) {
            Object lowest = request.getAttribute(LOWEST);
            if (!(lowest instanceof Decision previous) || decision.remaining() < previous.remaining()) {
                request.setAttribute(LOWEST, decision);
                response.setHeader(LIMIT, Integer.toString(decision.limit()));
                response.setHeader(REMAINING, Long.toString(decision.remaining()));
                response.setHeader(RESET, Long.toString(decision.resetSeconds()));
            }
        }
        return decision;
    }

    private static @Nullable HttpServletRequest currentRequest() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                ? attributes.getRequest()
                : null;
    }

    private static @Nullable HttpServletResponse currentResponse() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                ? attributes.getResponse()
                : null;
    }
}
