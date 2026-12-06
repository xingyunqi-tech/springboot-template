package tech.xingyunqi.template.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.xingyunqi.template.e2e.E2e.bearer;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class UserJourneyIT {

    private static final byte[] PNG = "\u0089PNG\r\n\u001a\ne2e-image".getBytes(StandardCharsets.ISO_8859_1);
    private static final String DEVICE_A = "e2e-device-a";
    private static final String DEVICE_B = "e2e-device-b";

    private final E2e api = new E2e();

    @Test
    void registerVerifyLoginRefreshSessionsAvatarLogout() {
        String email = E2e.uniqueEmail("journey");
        api.register(email);

        JsonNode message = api.waitForMail(email);
        assertThat(message.path("From").path("Address").asString()).isEqualTo("noreply@example.com");
        E2e.Response verified =
                api.json("POST", "/api/v1/auth/email/verify", Map.of(), Map.of("token", E2e.verifyToken(message)));
        assertThat(verified.status()).as(verified.text()).isEqualTo(200);

        JsonNode deviceA = api.login(email, E2e.PASSWORD, DEVICE_A);
        JsonNode deviceB = api.login(email, E2e.PASSWORD, DEVICE_B);
        E2e.Response me =
                api.get("/api/v1/me", bearer(deviceA.path("accessToken").asString()));
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.data().path("email").asString()).isEqualTo(email);
        assertThat(me.data().path("emailVerified").asBoolean()).isTrue();

        E2e.Response refreshed = api.json(
                "POST",
                "/api/v1/auth/refresh",
                Map.of("User-Agent", DEVICE_A),
                Map.of("refreshToken", deviceA.path("refreshToken").asString()));
        assertThat(refreshed.status()).as(refreshed.text()).isEqualTo(200);
        assertThat(refreshed.data().path("tokenType").asString()).isEqualTo("Bearer");
        assertThat(refreshed.data().path("refreshToken").asString())
                .isNotEqualTo(deviceA.path("refreshToken").asString());
        String tokenA = refreshed.data().path("accessToken").asString();

        E2e.Response sessions = api.get("/api/v1/me/sessions", bearer(tokenA));
        assertThat(sessions.status()).as(sessions.text()).isEqualTo(200);
        List<String> agents = new ArrayList<>();
        List<String> current = new ArrayList<>();
        for (JsonNode session : sessions.data()) {
            agents.add(session.path("userAgent").asString());
            if (session.path("current").asBoolean()) {
                current.add(session.path("userAgent").asString());
            }
        }
        assertThat(agents).containsExactlyInAnyOrder(E2e.REGISTER_AGENT, DEVICE_A, DEVICE_B);
        assertThat(current).containsExactly(DEVICE_A);

        assertThat(api.post("/api/v1/me/sessions/revoke-others", bearer(tokenA)).status())
                .isEqualTo(200);
        assertThat(api.get("/api/v1/me", bearer(deviceB.path("accessToken").asString()))
                        .status())
                .isEqualTo(401);

        E2e.Response uploaded = api.upload("avatar", tokenA, "e2e.png", "application/octet-stream", PNG);
        assertThat(uploaded.status()).as(uploaded.text()).isEqualTo(201);
        assertThat(uploaded.data().path("contentType").asString()).isEqualTo("image/png");
        E2e.Response updated = api.json(
                "PATCH",
                "/api/v1/me",
                bearer(tokenA),
                Map.of("avatarFileId", uploaded.data().path("id").asString()));
        assertThat(updated.status()).as(updated.text()).isEqualTo(200);
        String avatarUrl = updated.data().path("avatarUrl").asString();
        E2e.Response avatar = api.get(avatarUrl.substring(avatarUrl.indexOf("/api/v1/")));
        assertThat(avatar.status()).isEqualTo(200);
        assertThat(avatar.headers().first("Content-Type")).isEqualTo("image/png");
        assertThat(avatar.body()).isEqualTo(PNG);

        assertThat(api.post("/api/v1/auth/logout", bearer(tokenA)).status()).isEqualTo(200);
        assertThat(api.get("/api/v1/me", bearer(tokenA)).status()).isEqualTo(401);
    }

    @Test
    void createListUpdateAndDeleteTodos() {
        String email = E2e.uniqueEmail("todos");
        api.registerVerified(email);
        Map<String, String> auth =
                bearer(api.login(email, E2e.PASSWORD, DEVICE_A).path("accessToken").asString());

        E2e.Response created =
                api.json("POST", "/api/v1/todos", auth, Map.of("title", "ship B5", "dueDate", "2026-12-31"));
        assertThat(created.status()).as(created.text()).isEqualTo(201);
        String path = "/api/v1/todos/" + created.data().path("id").asString();

        E2e.Response listed = api.get("/api/v1/todos?sort=-createdAt", auth);
        assertThat(listed.data().path("total").asLong()).isEqualTo(1);

        E2e.Response updated = api.json(
                "PUT", path, auth, Map.of("title", "ship B5", "status", "done", "version", 0));
        assertThat(updated.status()).as(updated.text()).isEqualTo(200);
        assertThat(updated.data().path("status").asString()).isEqualTo("done");

        assertThat(api.delete(path, auth).status()).isEqualTo(200);
        assertThat(api.get(path, auth).status()).isEqualTo(404);
    }
}
