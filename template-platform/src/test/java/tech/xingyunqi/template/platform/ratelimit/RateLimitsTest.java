package tech.xingyunqi.template.platform.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;

class RateLimitsTest {

    private final Clock clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final RateLimitRule shared = RateLimitRule.parse("auth-test", "60/1m,2", true);
    private final RateLimitRule own = RateLimitRule.parse("svc-test", "60/1m,5", false);

    @BeforeEach
    void bindRequest() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest(), response));
    }

    @AfterEach
    void unbindRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void writesHeadersOfTheRuleWithFewestRemaining() {
        RateLimits limits = new RateLimits(new MemoryRateLimitStore(clock), true, null);
        limits.hit(own, "u:1");
        limits.hit(shared, "u:1");
        assertThat(response.getHeader(RateLimits.LIMIT)).isEqualTo("2");
        assertThat(response.getHeader(RateLimits.REMAINING)).isEqualTo("1");
        assertThat(response.getHeader(RateLimits.RESET)).isEqualTo("1");
    }

    @Test
    void rejectsWith429AndOnlyRetryAfter() {
        RateLimits limits = new RateLimits(new MemoryRateLimitStore(clock), true, null);
        limits.hit(shared, "u:1");
        limits.hit(shared, "u:1");
        assertThatThrownBy(() -> limits.hit(shared, "u:1")).isInstanceOfSatisfying(AppException.class, error -> {
            assertThat(error.errorCode()).isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
            assertThat(error.retryAfterSeconds()).isEqualTo(1);
        });
        assertThat(response.getHeader(RateLimits.LIMIT)).isNull();
        assertThat(response.getHeader(RateLimits.REMAINING)).isNull();
    }

    @Test
    void skipsPrivateRulesWhenDisabledButKeepsSharedRules() {
        RateLimits limits = new RateLimits(new MemoryRateLimitStore(clock), false, null);
        for (int i = 0; i < 10; i++) {
            limits.hit(own, "u:1");
        }
        limits.hit(shared, "u:1");
        limits.hit(shared, "u:1");
        assertThatThrownBy(() -> limits.hit(shared, "u:1")).isInstanceOf(AppException.class);
    }

    @Test
    void failsSharedRulesAndAllowsPrivateRulesWhenStoreIsDown() {
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        RateLimits limits = new RateLimits(new FailingStore(), true, meters);
        assertThat(limits.hit(own, "u:1").allowed()).isTrue();
        assertThatThrownBy(() -> limits.hit(shared, "u:1")).isInstanceOfSatisfying(AppException.class, error -> {
            assertThat(error.errorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
            assertThat(error.retryAfterSeconds()).isEqualTo(1);
        });
        assertThat(meters.counter("ratelimit.redis.errors").count()).isEqualTo(2);
    }

    @Test
    void countsOnlyRecordedFailures() {
        RateLimits limits = new RateLimits(new MemoryRateLimitStore(clock), true, null);
        limits.ensureAllowed(shared, "a:1");
        limits.recordFailure(shared, "a:1");
        limits.ensureAllowed(shared, "a:1");
        limits.recordFailure(shared, "a:1");
        assertThatThrownBy(() -> limits.ensureAllowed(shared, "a:1")).isInstanceOf(AppException.class);
        limits.clear(shared, "a:1");
        limits.ensureAllowed(shared, "a:1");
    }

    private static final class FailingStore implements RateLimitStore {

        @Override
        public Decision consume(String key, long interval, int burst) {
            throw new IllegalStateException("down");
        }

        @Override
        public Decision peek(String key, long interval, int burst) {
            throw new IllegalStateException("down");
        }

        @Override
        public void reset(String key) {
            throw new IllegalStateException("down");
        }
    }
}
