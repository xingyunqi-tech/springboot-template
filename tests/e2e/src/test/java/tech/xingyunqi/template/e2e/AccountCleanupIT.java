package tech.xingyunqi.template.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static tech.xingyunqi.template.e2e.E2e.bearer;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AccountCleanupIT {

    private static final byte[] PNG = "\u0089PNG\r\n\u001a\ne2e-cleanup".getBytes(StandardCharsets.ISO_8859_1);

    private final E2e api = new E2e();

    @Test
    void deletedAccountFilesAreRemovedByWorker() {
        String email = E2e.uniqueEmail("cleanup");
        api.registerVerified(email);
        String token = api.login(email, E2e.PASSWORD, "e2e-cleanup")
                .path("accessToken")
                .asString();

        E2e.Response uploaded = api.upload("avatar", token, "cleanup.png", "image/png", PNG);
        assertThat(uploaded.status()).as(uploaded.text()).isEqualTo(201);
        String url = uploaded.data().path("url").asString();
        String content = url.substring(url.indexOf("/api/v1/"));
        assertThat(api.get(content).status()).isEqualTo(200);

        E2e.Response deleted = api.json("DELETE", "/api/v1/me", bearer(token), Map.of());
        assertThat(deleted.status()).as(deleted.text()).isEqualTo(202);
        assertThat(api.get("/api/v1/me", bearer(token)).status()).isEqualTo(401);

        E2e.poll("file cleanup of " + email, () -> api.get(content).status() == 404);
    }
}
