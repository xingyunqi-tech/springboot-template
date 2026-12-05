package tech.xingyunqi.template.platform;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tech.xingyunqi.template.platform.idempotency.IdempotencyStore;
import tech.xingyunqi.template.platform.idempotency.RedisIdempotencyStore;
import tech.xingyunqi.template.platform.ratelimit.RateLimitStore;
import tech.xingyunqi.template.platform.ratelimit.RedisRateLimitStore;
import tech.xingyunqi.template.platform.security.RedisRevocationStore;
import tech.xingyunqi.template.platform.security.RevocationStore;
import tech.xingyunqi.template.platform.testapp.PlatformTestApplication;
import tech.xingyunqi.template.platform.testapp.TestContainers;
import tech.xingyunqi.template.platform.testapp.TestController;
import tech.xingyunqi.template.platform.testapp.TestTokens;

@ResourceLock(PlatformTestApplication.SPRING_BOOT_LOGGING)
@SpringBootTest(
        classes = PlatformTestApplication.class,
        properties = "spring.data.redis.url=${platform.test.redis-url}")
@AutoConfigureMockMvc
class RedisPlatformIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("platform.test.redis-url", TestContainers::redisUrl);
        registry.add("app.service-name", () -> "platform-test");
        registry.add("app.auth.issuer", () -> TestTokens.ISSUER);
        registry.add("app.auth.audience", () -> TestTokens.AUDIENCE);
        registry.add("app.auth.signing-key", () -> TestTokens.PRIVATE_PEM);
    }

    @Autowired
    MockMvcTester mvc;

    @Autowired
    StringRedisTemplate redis;

    @Autowired
    RateLimitStore rateLimitStore;

    @Autowired
    IdempotencyStore idempotencyStore;

    @Autowired
    RevocationStore revocationStore;

    @Test
    void usesRedisBackedStores() {
        assertThat(rateLimitStore).isInstanceOf(RedisRateLimitStore.class);
        assertThat(idempotencyStore).isInstanceOf(RedisIdempotencyStore.class);
        assertThat(revocationStore).isInstanceOf(RedisRevocationStore.class);
    }

    @Test
    void writesRateLimitStateUnderConventionKeys() {
        String ip = "198.51.100.7";
        assertThat(mvc.get().uri("/api/v1/test/limited").with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                }))
                .hasStatusOk();
        String key = "rl:" + TestController.TIGHT_RULE + ":ip:" + ip;
        assertThat(redis.opsForValue().get(key)).matches("\\d+");
        assertThat(redis.getExpire(key, TimeUnit.MILLISECONDS)).isPositive();
        assertThat(redis.opsForValue().get("rl:platform-test-default:ip:" + ip)).matches("\\d+");
    }

    @Test
    void storesIdempotencyRecordsUnderServicePrefix() {
        String key = UUID.randomUUID().toString();
        assertThat(mvc.post()
                        .uri("/api/v1/test/idempotent")
                        .contentType("application/json")
                        .content("{}")
                        .header("Idempotency-Key", key))
                .hasStatusOk();
        assertThat(redis.hasKey("platform-test:idem:ip:127.0.0.1:POST:/api/v1/test/idempotent:" + key))
                .isTrue();
    }

    @Test
    void rejectsTokensOfRevokedSessions() {
        String token = TestTokens.access(
                UUID.randomUUID(), List.of("user"), Instant.now().plus(5, ChronoUnit.MINUTES));
        assertThat(mvc.get().uri("/api/v1/test/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .hasStatusOk();
        String sid = sessionOf(token);
        revocationStore.revoke(sid, Duration.ofMinutes(16));
        assertThat(mvc.get().uri("/api/v1/test/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .hasStatus(401)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("common.unauthorized");
    }

    private static String sessionOf(String token) {
        try {
            return com.nimbusds.jwt.SignedJWT.parse(token).getJWTClaimsSet().getStringClaim("sid");
        } catch (java.text.ParseException e) {
            throw new IllegalStateException(e);
        }
    }
}
