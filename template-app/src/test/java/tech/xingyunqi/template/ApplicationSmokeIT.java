package tech.xingyunqi.template;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tech.xingyunqi.template.platform.idempotency.IdempotencyStore;
import tech.xingyunqi.template.platform.idempotency.RedisIdempotencyStore;
import tech.xingyunqi.template.platform.ratelimit.RateLimitStore;
import tech.xingyunqi.template.platform.ratelimit.RedisRateLimitStore;
import tech.xingyunqi.template.platform.security.RedisRevocationStore;
import tech.xingyunqi.template.platform.security.RevocationStore;
import tech.xingyunqi.template.support.AppTest;
import tech.xingyunqi.template.support.TestEnvironment;

@AppTest
class ApplicationSmokeIT {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    RateLimitStore rateLimitStore;

    @Autowired
    IdempotencyStore idempotencyStore;

    @Autowired
    RevocationStore revocationStore;

    @Test
    void reportsLivenessAndReadinessWithDatabaseAndRedis() {
        assertThat(mvc.get().uri("/health/live"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status")
                .isEqualTo("UP");
        assertThat(mvc.get().uri("/health/ready"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status")
                .isEqualTo("UP");
    }

    @Test
    void servesMetricsOnlyWithToken() {
        assertThat(mvc.get().uri("/metrics")).hasStatus(401);
        assertThat(mvc.get()
                        .uri("/metrics")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestEnvironment.METRICS_TOKEN))
                .hasStatusOk()
                .bodyText()
                .contains("jvm_");
    }

    @Test
    void servesOpenApiDocumentOutsideApiPrefix() {
        assertThat(mvc.get().uri("/openapi.json"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.components.securitySchemes.bearerAuth.scheme")
                .isEqualTo("bearer");
    }

    @Test
    void answersUnknownApiRoutesWithNotFoundEnvelope() {
        assertThat(mvc.get().uri("/api/v1/missing").header(HttpHeaders.ACCEPT_LANGUAGE, "en"))
                .hasStatus(404)
                .bodyJson()
                .isLenientlyEqualTo("{\"code\":40400,\"errorKey\":\"common.notFound\",\"message\":\"Not found\"}");
    }

    @Test
    void usesRedisBackedPlatformStores() {
        assertThat(rateLimitStore).isInstanceOf(RedisRateLimitStore.class);
        assertThat(idempotencyStore).isInstanceOf(RedisIdempotencyStore.class);
        assertThat(revocationStore).isInstanceOf(RedisRevocationStore.class);
    }
}
