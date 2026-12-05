package tech.xingyunqi.template.auth.provider;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.Signature;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.xingyunqi.template.support.Api;
import tech.xingyunqi.template.support.AppTest;
import tech.xingyunqi.template.support.StubServer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@AppTest
class ProviderAuthIT {

    static final StubServer WECHAT = new StubServer();
    static final StubServer ALIPAY = new StubServer();
    static final KeyPair ALIPAY_KEYS = rsa();

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JsonMapper json;

    Api api;

    @DynamicPropertySource
    static void providers(DynamicPropertyRegistry registry) {
        registry.add("app.wechat.mini-app-id", () -> "mini-id");
        registry.add("app.wechat.mini-app-secret", () -> "mini-secret");
        registry.add("app.wechat.app-id", () -> "app-id");
        registry.add("app.wechat.app-secret", () -> "app-secret");
        registry.add("app.wechat.api-base", WECHAT::url);
        registry.add("app.alipay.app-id", () -> "alipay-id");
        registry.add(
                "app.alipay.private-key", () -> pem(ALIPAY_KEYS.getPrivate().getEncoded()));
        registry.add("app.alipay.public-key", () -> pem(ALIPAY_KEYS.getPublic().getEncoded()));
        registry.add("app.alipay.gateway", () -> ALIPAY.url() + "/gateway.do");
    }

    @AfterAll
    static void stop() {
        WECHAT.close();
        ALIPAY.close();
    }

    @BeforeEach
    void setUp() {
        api = new Api(mvc, json);
    }

    @Test
    void listsConfiguredProviders() {
        assertThat(api.get("/api/v1/auth/providers", null))
                .bodyJson()
                .extractingPath("$.data[*].id")
                .asArray()
                .containsExactly("wechat_miniapp", "wechat_app", "alipay");
    }

    @Test
    void sharesAccountBetweenWechatAppsThroughUnionId() {
        String union = "union-" + UUID.randomUUID();
        String miniOpenId = "mini-" + UUID.randomUUID();
        String appOpenId = "app-" + UUID.randomUUID();
        WECHAT.on("/sns/jscode2session", request -> reply(Map.of("openid", miniOpenId, "session_key", "k")));
        JsonNode first = api.data(login("wechat_miniapp", "code-1"));
        assertThat(first.path("user").path("hasPassword").asBoolean()).isFalse();
        WECHAT.on("/sns/jscode2session", request -> reply(Map.of("openid", miniOpenId, "unionid", union)));
        assertThat(api.data(login("wechat_miniapp", "code-2")).path("user").path("id"))
                .isEqualTo(first.path("user").path("id"));
        WECHAT.on("/sns/oauth2/access_token", request -> reply(Map.of("openid", appOpenId, "unionid", union)));
        assertThat(api.data(login("wechat_app", "code-3")).path("user").path("id"))
                .isEqualTo(first.path("user").path("id"));
    }

    @Test
    void mapsInvalidCodeAndUpstreamFailure() {
        WECHAT.on("/sns/jscode2session", request -> reply(Map.of("errcode", 40029, "errmsg", "invalid code")));
        assertThat(login("wechat_miniapp", "bad"))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("auth.providerCodeInvalid");
        WECHAT.on("/sns/jscode2session", request -> new StubServer.Reply(500, "oops"));
        assertThat(login("wechat_miniapp", "any"))
                .hasStatus(502)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("common.badGateway");
        assertThat(login("unknown", "any")).hasStatus(404);
    }

    @Test
    void logsInWithAlipayUserIdFromSignedResponse() {
        String userId = "2088" + Math.abs(UUID.randomUUID().getLeastSignificantBits() % 1_000_000_000L);
        ALIPAY.on("/gateway.do", request -> alipay("{\"user_id\":\"" + userId + "\",\"access_token\":\"t\"}", true));
        JsonNode first = api.data(login("alipay", "auth-code"));
        assertThat(api.data(login("alipay", "auth-code-2")).path("user").path("id"))
                .isEqualTo(first.path("user").path("id"));
        assertThat(ALIPAY.requests().getLast().uri()).contains("method=alipay.system.oauth.token", "sign=");
        String forged = "{\"user_id\":\"2088000000000001\"}";
        ALIPAY.on("/gateway.do", request -> {
            StubServer.Reply genuine = alipay("{\"user_id\":\"" + userId + "\"}", true);
            return new StubServer.Reply(
                    200,
                    genuine.body()
                            .replace(",\"sign\"", ",\"alipay_system_oauth_token_response\":" + forged + ",\"sign\""));
        });
        assertThat(api.data(login("alipay", "duplicated")).path("user").path("id"))
                .isEqualTo(first.path("user").path("id"));
        ALIPAY.on("/gateway.do", request -> alipay("{\"user_id\":\"" + userId + "\"}", false));
        assertThat(login("alipay", "auth-code")).hasStatus(502);
        ALIPAY.on("/gateway.do", request -> alipayError("{\"code\":\"40002\",\"sub_code\":\"isv.code-invalid\"}"));
        assertThat(login("alipay", "expired")).hasStatus(422);
    }

    private MvcTestResult login(String provider, String code) {
        return api.post("/api/v1/auth/providers/" + provider + "/login", Map.of("code", code), null);
    }

    private StubServer.Reply reply(Map<String, Object> body) {
        return new StubServer.Reply(200, json.writeValueAsString(body));
    }

    private static StubServer.Reply alipay(String content, boolean validSignature) {
        String signature = sign(validSignature ? content : content + " ");
        return new StubServer.Reply(
                200, "{\"alipay_system_oauth_token_response\":" + content + ",\"sign\":\"" + signature + "\"}");
    }

    private static StubServer.Reply alipayError(String content) {
        return new StubServer.Reply(200, "{\"error_response\":" + content + ",\"sign\":\"" + sign(content) + "\"}");
    }

    private static String sign(String content) {
        try {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(ALIPAY_KEYS.getPrivate());
            signature.update(content.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signature.sign());
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String pem(byte[] der) {
        return Base64.getEncoder().encodeToString(der);
    }

    private static KeyPair rsa() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
