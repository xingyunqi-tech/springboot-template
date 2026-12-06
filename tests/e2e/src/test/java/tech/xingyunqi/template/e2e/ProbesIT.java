package tech.xingyunqi.template.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

class ProbesIT {

    private static final String METRICS_TOKEN = "ci_metrics_token_0123456789abcdef";

    private final E2e api = new E2e();

    @ParameterizedTest
    @ValueSource(strings = {"/health/live", "/health/ready"})
    void probesReportUpWithoutEnvelope(String path) {
        E2e.Response response = api.get(path);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().path("status").asString()).isEqualTo("UP");
    }

    @Test
    void unknownRouteReturnsNotFoundEnvelope() {
        E2e.Response response = api.get("/api/v1/nope");

        assertThat(response.status()).isEqualTo(404);
        assertThat(response.json().path("errorKey").asString()).isEqualTo("common.notFound");
        assertThat(response.headers().first("X-Request-Id")).isNotBlank();
    }

    @Test
    void servesCheckedInOpenApiPaths() throws IOException {
        Path exported = Path.of(System.getProperty("repo.root", "../.."), "openapi", "openapi.json");
        JsonNode expected = E2e.JSON.readTree(Files.readAllBytes(exported));

        E2e.Response response = api.get("/openapi.json");

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.json().path("paths")).isEqualTo(expected.path("paths"));
    }

    @Test
    void publishesSigningKeyAsJwks() {
        E2e.Response response = api.get("/.well-known/jwks.json");

        assertThat(response.status()).isEqualTo(200);
        JsonNode key = response.json().path("keys").get(0);
        assertThat(key.path("kty").asString()).isEqualTo("OKP");
        assertThat(key.path("crv").asString()).isEqualTo("Ed25519");
    }

    @Test
    void requiresTokenForMetrics() {
        assertThat(api.get("/metrics").status()).isEqualTo(401);
        api.get("/health/live");

        E2e.Response response = api.get("/metrics", E2e.bearer(METRICS_TOKEN));

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.text()).contains("http_server_request_duration_seconds_bucket");
    }

    @Test
    void seededAdminCanListUsers() {
        String token = api.login(E2e.SEED_ADMIN, E2e.SEED_PASSWORD, "e2e-admin")
                .path("accessToken")
                .asString();

        E2e.Response users = api.get("/api/v1/users?pageSize=5", E2e.bearer(token));

        assertThat(users.status()).as(users.text()).isEqualTo(200);
        assertThat(users.data().path("total").asLong()).isPositive();
        assertThat(api.get("/api/v1/users", Map.of()).status()).isEqualTo(401);
    }
}
