package tech.xingyunqi.template.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.xingyunqi.template.support.Accounts;
import tech.xingyunqi.template.support.Api;
import tech.xingyunqi.template.support.AppTest;
import tech.xingyunqi.template.support.Images;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@AppTest
class FilesIT {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JsonMapper json;

    @Autowired
    JdbcTemplate jdbc;

    Api api;
    Accounts.Account owner;

    @BeforeEach
    void setUp() {
        api = new Api(mvc, json);
        owner = new Accounts(api, jdbc).register("files");
    }

    @Test
    void uploadsAvatarAndServesContentThroughSignedUrl() {
        byte[] png = Images.png(64);
        MvcTestResult uploaded =
                api.upload("avatar", "../me.png", "application/octet-stream", png, owner.accessToken());
        assertThat(uploaded).hasStatus(201);
        JsonNode file = api.data(uploaded);
        assertThat(file.path("name").asString()).isEqualTo("me.png");
        assertThat(file.path("contentType").asString()).isEqualTo("image/png");
        assertThat(file.path("size").asLong()).isEqualTo(64);
        assertThat(file.path("purpose").asString()).isEqualTo("avatar");
        String url = file.path("url").asString();
        assertThat(url).startsWith("/api/v1/files/" + file.path("id").asString() + "/content?expires=");
        MvcTestResult content = api.get(url, null);
        assertThat(content).hasStatusOk().hasHeader("X-Content-Type-Options", "nosniff");
        assertThat(content.getResponse().getContentAsByteArray()).isEqualTo(png);
        assertThat(content.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
                .isNull();
        assertThat(api.data(api.get("/api/v1/files/" + file.path("id").asString(), owner.accessToken()))
                        .path("id"))
                .isEqualTo(file.path("id"));
    }

    @Test
    void rejectsTamperedOrExpiredSignature() {
        JsonNode file = api.data(api.upload("avatar", "a.png", "image/png", Images.png(32), owner.accessToken()));
        String url = file.path("url").asString();
        assertThat(api.get(url.replaceFirst("signature=.", "signature=0"), null))
                .hasStatus(404)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("common.notFound");
        assertThat(api.get(url.replaceFirst("expires=\\d+", "expires=1"), null)).hasStatus(404);
        String path = "/api/v1/files/" + file.path("id").asString() + "/content";
        assertThat(api.get(path, null)).hasStatus(404);
        assertThat(api.get(path + "?expires=abc&signature=x", null))
                .hasStatus(404)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("common.notFound");
    }

    @Test
    void detectsTypeFromContentInsteadOfDeclaredType() {
        assertThat(api.upload(
                        "avatar",
                        "fake.png",
                        "image/png",
                        "not an image at all".getBytes(StandardCharsets.UTF_8),
                        owner.accessToken()))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("file.typeNotAllowed");
    }

    @Test
    void rejectsUnknownPurposeAndOversizedFile() {
        assertThat(api.upload("unknown", "a.png", "image/png", Images.png(32), owner.accessToken()))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0].field")
                .isEqualTo("purpose");
        assertThat(api.upload("avatar", "big.png", "image/png", Images.png((5 << 20) + 1), owner.accessToken()))
                .hasStatus(413)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("file.tooLarge");
    }

    @Test
    void hidesFilesOfOtherUsers() {
        JsonNode file = api.data(api.upload("avatar", "a.png", "image/png", Images.png(32), owner.accessToken()));
        Accounts.Account other = new Accounts(new Api(mvc, json), jdbc).register("other");
        assertThat(api.get("/api/v1/files/" + file.path("id").asString(), other.accessToken()))
                .hasStatus(404);
        assertThat(api.upload("avatar", "a.png", "image/png", Images.png(32), null))
                .hasStatus(401);
    }

    @Test
    void requiresImageWhenSettingAvatar() {
        JsonNode file = api.data(api.upload("avatar", "a.png", "image/png", Images.png(32), owner.accessToken()));
        Accounts.Account other = new Accounts(new Api(mvc, json), jdbc).register("thief");
        assertThat(api.send(
                        "PATCH",
                        "/api/v1/me",
                        Map.of("avatarFileId", file.path("id").asString()),
                        other.accessToken()))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0].rule")
                .isEqualTo("exists");
        JsonNode me = api.data(api.send(
                "PATCH", "/api/v1/me", Map.of("avatarFileId", file.path("id").asString()), owner.accessToken()));
        assertThat(me.path("avatarUrl").asString())
                .contains("/api/v1/files/" + file.path("id").asString());
    }
}
