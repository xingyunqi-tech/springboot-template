package tech.xingyunqi.template.platform;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.xingyunqi.template.platform.testapp.PlatformWebTest;
import tech.xingyunqi.template.platform.testapp.TestController;
import tech.xingyunqi.template.platform.testapp.TestTokens;

class WebBehaviourTest extends PlatformWebTest {

    @Autowired
    TestController controller;

    private MvcTestResult post(String uri, String body, String... headers) {
        var request =
                mvc.post().uri(uri).contentType(MediaType.APPLICATION_JSON).content(body);
        for (int i = 0; i < headers.length; i += 2) {
            request = request.header(headers[i], headers[i + 1]);
        }
        return request.exchange();
    }

    @Test
    void mapsBeanValidationErrorsToFieldRules() {
        String body = "{\"name\":\"\",\"email\":\"bad\",\"items\":[{\"qty\":0}]}";
        assertThat(post("/api/v1/test/validate", body, HttpHeaders.ACCEPT_LANGUAGE, "en"))
                .hasStatus(422)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {"code":42200,"errorKey":"common.validationFailed","message":"Validation failed",
                         "data":{"errors":[
                           {"field":"email","rule":"email","message":"Invalid email address"},
                           {"field":"items[0].qty","rule":"min","params":{"min":1},"message":"Must be at least 1"},
                           {"field":"name","rule":"required","message":"Required"}]}}""");
    }

    @Test
    void countsStringLengthInCodePoints() {
        assertThat(post("/api/v1/test/validate", "{\"name\":\"😀😀😀😀😀\",\"items\":[{\"qty\":1}]}"))
                .hasStatus(201);
        assertThat(post("/api/v1/test/validate", "{\"name\":\"😀😀😀😀😀😀\",\"items\":[{\"qty\":1}]}"))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0]")
                .isEqualTo(Map.of(
                        "field", "name", "rule", "maxLength", "params", Map.of("max", 5), "message", "长度不能超过 5 个字符"));
    }

    @Test
    void reportsItemCountAndTypeErrors() {
        assertThat(post("/api/v1/test/validate", "{\"name\":\"a\",\"items\":[]}"))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0].rule")
                .isEqualTo("minItems");
        assertThat(post("/api/v1/test/validate", "{\"name\":\"a\",\"items\":[{\"qty\":\"1\"}]}"))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0]")
                .isEqualTo(Map.of("field", "items[0].qty", "rule", "type", "message", "类型不正确"));
    }

    @Test
    void reportsUnparsableDateStringsAsFormat() {
        String valid = "{\"name\":\"a\",\"items\":[{\"qty\":1}],";
        assertThat(post("/api/v1/test/validate", valid + "\"day\":\"2026-13-01\"}"))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0]")
                .isEqualTo(Map.of(
                        "field", "day", "rule", "format", "params", Map.of("format", "date"), "message", "格式不正确"));
        assertThat(post("/api/v1/test/validate", valid + "\"at\":\"2026-11-17\"}"))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0]")
                .isEqualTo(Map.of(
                        "field", "at", "rule", "format", "params", Map.of("format", "date-time"), "message", "格式不正确"));
        for (String day : List.of("2026-02-30", "17/11/2026", "", "2026-11-17T10:30:00Z", "2026-11-17T00:00:00")) {
            assertThat(post("/api/v1/test/validate", valid + "\"day\":\"" + day + "\"}"))
                    .hasStatus(422)
                    .bodyJson()
                    .extractingPath("$.data.errors[0].rule")
                    .isEqualTo("format");
        }
        for (String at : List.of(
                "2026-11-17T16:00:00",
                "2026-11-17T16:00Z",
                "2026-11-17T16:00:00+08",
                "2026-11-17 16:00:00Z",
                "2026-11-17t16:00:00z",
                "2026-11-17T25:00:00Z")) {
            assertThat(post("/api/v1/test/validate", valid + "\"at\":\"" + at + "\"}"))
                    .hasStatus(422)
                    .bodyJson()
                    .extractingPath("$.data.errors[0].rule")
                    .isEqualTo("format");
        }
        assertThat(post("/api/v1/test/validate", valid + "\"day\":1700000000}"))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0].rule")
                .isEqualTo("type");
        assertThat(post("/api/v1/test/validate", valid + "\"day\":true}"))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0].rule")
                .isEqualTo("type");
        assertThat(post("/api/v1/test/validate", valid + "\"at\":1700000000}"))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0].rule")
                .isEqualTo("type");
    }

    @Test
    void prefixesQueryAndPathParameterErrors() {
        assertThat(mvc.get().uri("/api/v1/test/items/abc?size=1"))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0]")
                .isEqualTo(Map.of("field", "path.id", "rule", "type", "message", "类型不正确"));
        assertThat(mvc.get().uri("/api/v1/test/items/1?size=11"))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0]")
                .isEqualTo(Map.of(
                        "field", "query.size", "rule", "max", "params", Map.of("max", 10), "message", "不能大于 10"));
        assertThat(mvc.get().uri("/api/v1/test/items/1"))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0]")
                .isEqualTo(Map.of("field", "query.size", "rule", "required", "message", "不能为空"));
        assertThat(mvc.get().uri("/api/v1/test/pages?pageSize=101"))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0].rule")
                .isEqualTo("max");
        assertThat(mvc.get().uri("/api/v1/test/pages?pageSize=101"))
                .bodyJson()
                .extractingPath("$.data.errors[0].field")
                .isEqualTo("query.pageSize");
    }

    @Test
    void returnsCreatedStatusWithEnvelope() {
        assertThat(post("/api/v1/test/validate", "{\"name\":\"a\",\"items\":[{\"qty\":1}]}"))
                .hasStatus(201)
                .bodyJson()
                .extractingPath("$.data.name")
                .isEqualTo("a");
    }

    @Test
    void rejectsOversizedBodiesAndUnsupportedMediaTypes() {
        assertThat(post("/api/v1/test/echo", "{\"a\":\"" + "x".repeat(2048) + "\"}"))
                .hasStatus(413)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("common.payloadTooLarge");
        assertThat(mvc.post()
                        .uri("/api/v1/test/echo")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("x"))
                .hasStatus(415)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("common.unsupportedMediaType");
    }

    @Test
    void enforcesRecentLoginAndVerifiedEmail() {
        String recent = TestTokens.access(
                UUID.randomUUID(), List.of("user"), Instant.now().plus(5, ChronoUnit.MINUTES));
        assertThat(mvc.post().uri("/api/v1/test/recent").header(HttpHeaders.AUTHORIZATION, "Bearer " + recent))
                .hasStatusOk();
        String stale = TestTokens.access(
                UUID.randomUUID(),
                List.of("user"),
                Instant.now().plus(5, ChronoUnit.MINUTES),
                Instant.now().minus(11, ChronoUnit.MINUTES),
                false);
        assertThat(mvc.post().uri("/api/v1/test/recent").header(HttpHeaders.AUTHORIZATION, "Bearer " + stale))
                .hasStatus(403)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("auth.reauthRequired");
        assertThat(mvc.post().uri("/api/v1/test/verified").header(HttpHeaders.AUTHORIZATION, "Bearer " + stale))
                .hasStatus(403)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("auth.emailNotVerified");
    }

    @Test
    void replaysIdempotentResponsesForSameKeyAndBody() throws Exception {
        String key = UUID.randomUUID().toString();
        MvcTestResult first = post("/api/v1/test/idempotent", "{\"a\":1}", "Idempotency-Key", key);
        assertThat(first).hasStatusOk();
        String body = first.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(post("/api/v1/test/idempotent", "{\"a\":1}", "Idempotency-Key", key))
                .hasStatusOk()
                .bodyText()
                .isEqualTo(body);
        assertThat(post("/api/v1/test/idempotent", "{\"a\":2}", "Idempotency-Key", key))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("common.idempotencyKeyMismatch");
        assertThat(controller.calls(key)).isEqualTo(1);
    }

    @Test
    void replaysClientErrorsWithCurrentRequestId() {
        String key = UUID.randomUUID().toString();
        assertThat(post("/api/v1/test/idempotent/conflict", "{}", "Idempotency-Key", key, "X-Request-Id", "first"))
                .hasStatus(409)
                .bodyJson()
                .extractingPath("$.requestId")
                .isEqualTo("first");
        assertThat(post("/api/v1/test/idempotent/conflict", "{}", "Idempotency-Key", key, "X-Request-Id", "second"))
                .hasStatus(409)
                .hasHeader("X-Request-Id", "second")
                .bodyJson()
                .isLenientlyEqualTo("{\"errorKey\":\"common.conflict\",\"requestId\":\"second\"}");
        assertThat(controller.calls(key)).isEqualTo(1);
    }

    @Test
    void releasesKeyAfterServerError() {
        String key = UUID.randomUUID().toString();
        assertThat(post("/api/v1/test/idempotent/failure", "{}", "Idempotency-Key", key))
                .hasStatus(500)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("common.internalError");
        assertThat(post("/api/v1/test/idempotent/failure", "{}", "Idempotency-Key", key))
                .hasStatusOk();
        assertThat(controller.calls(key)).isEqualTo(2);
    }

    @Test
    void hidesExceptionDetailsInServerErrors() {
        assertThat(post(
                        "/api/v1/test/idempotent/failure",
                        "{}",
                        "Idempotency-Key",
                        UUID.randomUUID().toString()))
                .hasStatus(500)
                .bodyText()
                .doesNotContain("boom", "IllegalStateException");
    }

    @Test
    void rejectsConcurrentRequestWithSameKeyWhileInProgress() throws Exception {
        String key = UUID.randomUUID().toString();
        CompletableFuture<MvcTestResult> first =
                CompletableFuture.supplyAsync(() -> post("/api/v1/test/idempotent/slow", "{}", "Idempotency-Key", key));
        try {
            assertThat(controller.entered(key).await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(post("/api/v1/test/idempotent/slow", "{}", "Idempotency-Key", key))
                    .hasStatus(409)
                    .bodyJson()
                    .extractingPath("$.errorKey")
                    .isEqualTo("common.idempotencyInProgress");
        } finally {
            controller.release(key).countDown();
        }
        assertThat(first.get(10, TimeUnit.SECONDS)).hasStatusOk();
        assertThat(controller.calls(key)).isEqualTo(1);
    }

    @Test
    void validatesIdempotencyKeyLength() {
        assertThat(post("/api/v1/test/idempotent", "{}", "Idempotency-Key", "k".repeat(256)))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0].field")
                .isEqualTo("header.Idempotency-Key");
    }

    @Test
    void ignoresIdempotencyKeyOnOtherHandlers() {
        assertThat(post("/api/v1/test/echo", "{\"a\":1}", "Idempotency-Key", "k1"))
                .hasStatusOk();
        assertThat(post("/api/v1/test/echo", "{\"a\":2}", "Idempotency-Key", "k1"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.data.a")
                .isEqualTo(2);
    }

    @Test
    void appliesDeclaredRateLimitRulesWithHeaders() {
        assertThat(limited())
                .hasStatusOk()
                .hasHeader("X-RateLimit-Limit", "2")
                .hasHeader("X-RateLimit-Remaining", "1")
                .containsHeader("X-RateLimit-Reset");
        assertThat(limited()).hasStatusOk();
        assertThat(limited())
                .hasStatus(429)
                .doesNotContainHeader("X-RateLimit-Limit")
                .doesNotContainHeader("X-RateLimit-Remaining")
                .doesNotContainHeader("X-RateLimit-Reset")
                .containsHeader(HttpHeaders.RETRY_AFTER)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("common.tooManyRequests");
    }

    private MvcTestResult limited() {
        return mvc.get()
                .uri("/api/v1/test/limited")
                .with(request -> {
                    request.setRemoteAddr("203.0.113.7");
                    return request;
                })
                .exchange();
    }

    @Test
    void answersCorsPreflightOnApiRoutes() {
        assertThat(mvc.options()
                        .uri("/api/v1/test/echo")
                        .header(HttpHeaders.ORIGIN, "https://app.example.com")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Idempotency-Key"))
                .hasStatusOk()
                .hasHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "https://app.example.com")
                .doesNotContainHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS)
                .satisfies(
                        result -> assertThat(result.getResponse().getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS))
                                .containsIgnoringCase("Idempotency-Key"));
    }

    @Test
    void exposesRateLimitHeadersToCrossOriginCallers() {
        assertThat(mvc.get().uri("/api/v1/test/ping").header(HttpHeaders.ORIGIN, "https://app.example.com"))
                .hasStatusOk()
                .satisfies(
                        result -> assertThat(result.getResponse().getHeader(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS))
                                .contains("X-RateLimit-Limit", "Retry-After"));
    }

    @Test
    void leavesOperationsRoutesWithoutCors() {
        assertThat(mvc.options()
                        .uri("/health/live")
                        .header(HttpHeaders.ORIGIN, "https://app.example.com")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .doesNotContainHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN);
    }
}
