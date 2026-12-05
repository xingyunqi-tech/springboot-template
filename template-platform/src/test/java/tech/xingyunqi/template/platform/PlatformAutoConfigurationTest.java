package tech.xingyunqi.template.platform;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import tech.xingyunqi.template.platform.testapp.PlatformTestApplication;
import tech.xingyunqi.template.platform.testapp.TestTokens;
import tech.xingyunqi.template.platform.web.ApiResponseAdvice;
import tech.xingyunqi.template.platform.web.GlobalExceptionHandler;

@SpringBootTest(classes = PlatformTestApplication.class)
@AutoConfigureMockMvc
class PlatformAutoConfigurationTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("app.service-name", () -> "platform-test");
        registry.add("app.auth.issuer", () -> TestTokens.ISSUER);
        registry.add("app.auth.audience", () -> TestTokens.AUDIENCE);
        registry.add("app.auth.signing-key", () -> TestTokens.PRIVATE_PEM);
        registry.add("app.metrics-token", () -> METRICS_TOKEN);
        registry.add("app.mail.host", () -> "");
    }

    static final String METRICS_TOKEN = "metrics-token-for-tests";

    @Autowired
    MockMvcTester mvc;

    @Autowired
    ApplicationContext context;

    @Test
    void wrapsSuccessfulResponsesInEnvelopeWithRequestId() {
        assertThat(mvc.get().uri("/api/v1/test/ping").header("X-Request-Id", "req-1"))
                .hasStatusOk()
                .hasHeader("X-Request-Id", "req-1")
                .bodyJson()
                .isStrictlyEqualTo("{\"code\":0,\"message\":\"ok\",\"data\":\"pong\"}");
    }

    @Test
    void rejectsAnonymousRequestToProtectedHandlerWith401() {
        assertThat(mvc.get().uri("/api/v1/test/me").header("X-Request-Id", "req-2"))
                .hasStatus(401)
                .hasHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .bodyJson()
                .isStrictlyEqualTo("{\"code\":40100,\"message\":\"未登录或登录已失效\","
                        + "\"errorKey\":\"common.unauthorized\",\"data\":null,\"requestId\":\"req-2\"}");
    }

    @Test
    void acceptsValidAccessToken() {
        UUID userId = UUID.randomUUID();
        String token = TestTokens.access(userId, List.of("user"), Instant.now().plus(5, ChronoUnit.MINUTES));
        assertThat(mvc.get().uri("/api/v1/test/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.data")
                .isEqualTo(userId.toString());
    }

    @Test
    void reportsExpiredAccessTokenAsTokenExpired() {
        String token = TestTokens.access(
                UUID.randomUUID(), List.of("user"), Instant.now().minus(5, ChronoUnit.MINUTES));
        assertThat(mvc.get().uri("/api/v1/test/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .hasStatus(401)
                .hasHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\"")
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("auth.tokenExpired");
    }

    @Test
    void ignoresInvalidTokenOnPublicHandler() {
        assertThat(mvc.get().uri("/api/v1/test/ping").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .hasStatusOk();
    }

    @Test
    void enforcesPermissionsAndWritesVoidEnvelope() {
        String user = TestTokens.access(
                UUID.randomUUID(), List.of("user"), Instant.now().plus(5, ChronoUnit.MINUTES));
        assertThat(mvc.post().uri("/api/v1/test/admin").header(HttpHeaders.AUTHORIZATION, "Bearer " + user))
                .hasStatus(403)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("common.forbidden");
        String admin = TestTokens.access(
                UUID.randomUUID(), List.of("admin"), Instant.now().plus(5, ChronoUnit.MINUTES));
        assertThat(mvc.post().uri("/api/v1/test/admin").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .hasStatusOk()
                .bodyJson()
                .isStrictlyEqualTo("{\"code\":0,\"message\":\"ok\",\"data\":null}");
    }

    @Test
    void translatesErrorMessagesByAcceptLanguage() {
        assertThat(mvc.get().uri("/api/v1/test/missing").header(HttpHeaders.ACCEPT_LANGUAGE, "en-US,en;q=0.9"))
                .hasStatus(404)
                .bodyJson()
                .extractingPath("$.message")
                .isEqualTo("Not found");
    }

    @Test
    void reportsMalformedJsonAs400() {
        assertThat(mvc.post()
                        .uri("/api/v1/test/echo")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .hasStatus(400)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("common.malformedJson");
    }

    @Test
    void reportsWrongMethodAs405WithAllowHeader() {
        assertThat(mvc.delete().uri("/api/v1/test/ping")).hasStatus(405).hasHeader(HttpHeaders.ALLOW, "GET");
    }

    @Test
    void servesOpenApiDocumentWithoutEnvelope() {
        assertThat(mvc.get().uri("/openapi.json"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.components.securitySchemes.bearerAuth.scheme")
                .isEqualTo("bearer");
    }

    @Test
    void servesHealthProbesWithoutEnvelope() {
        assertThat(mvc.get().uri("/health/live"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status")
                .isEqualTo("UP");
        assertThat(mvc.get().uri("/health/ready")).hasStatusOk();
    }

    @Test
    void requiresMetricsTokenForMetrics() {
        assertThat(mvc.get().uri("/metrics")).hasStatus(401).hasHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        assertThat(mvc.get().uri("/metrics").header(HttpHeaders.AUTHORIZATION, "Bearer wrong"))
                .hasStatus(401)
                .hasHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\"");
        assertThat(mvc.get().uri("/metrics").header(HttpHeaders.AUTHORIZATION, "Bearer " + METRICS_TOKEN))
                .hasStatusOk();
    }

    @Test
    void ignoresInvalidTokenOnDocumentation() {
        assertThat(mvc.get().uri("/openapi.json").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .hasStatusOk();
    }

    @Test
    void registersPlatformComponentsOnlyOnceAndSkipsBlankMailHost() {
        assertThat(context.getBeansOfType(GlobalExceptionHandler.class)).hasSize(1);
        assertThat(context.getBeansOfType(ApiResponseAdvice.class)).hasSize(1);
        assertThat(context.getBeansOfType(ErrorController.class)).hasSize(1);
        assertThat(context.getBeansOfType(JavaMailSender.class)).isEmpty();
    }
}
