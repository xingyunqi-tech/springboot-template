package tech.xingyunqi.template.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jwt.SignedJWT;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tech.xingyunqi.template.mail.MailOutbox;
import tech.xingyunqi.template.platform.mail.MailMessage;
import tech.xingyunqi.template.support.Api;
import tech.xingyunqi.template.support.AppTest;
import tech.xingyunqi.template.verification.SmsCodes;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@AppTest
@RecordApplicationEvents
class AuthIT {

    private static final String PASSWORD = "correct horse battery";

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JsonMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ApplicationEvents events;

    Api api;

    @BeforeEach
    void setUp() {
        api = new Api(mvc, json);
    }

    @Test
    void registersWithEmailAndSendsVerificationMail() {
        String email = unique("Reg@Example.com");
        MvcTestResult result = register(email);
        assertThat(result).hasStatus(201);
        JsonNode data = api.data(result);
        assertThat(data.path("tokenType").asString()).isEqualTo("Bearer");
        assertThat(data.path("expiresIn").asLong()).isEqualTo(900);
        JsonNode user = data.path("user");
        assertThat(user.path("email").asString()).isEqualTo(email.toLowerCase(Locale.ROOT));
        assertThat(user.path("emailVerified").asBoolean()).isFalse();
        assertThat(user.path("hasPassword").asBoolean()).isTrue();
        assertThat(user.path("status").asString()).isEqualTo("active");
        assertThat(user.path("roles").toString()).isEqualTo("[\"user\"]");
        assertThat(user.has("avatarUrl")).isTrue();
        assertThat(mail("verify-email", email.toLowerCase(Locale.ROOT))
                        .variables()
                        .get("link")
                        .toString())
                .contains("/verify-email?token=");
        assertThat(register(email))
                .hasStatus(409)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("user.emailTaken");
    }

    @Test
    void verifiesEmailOnceAndIssuesVerifiedClaimOnNextLogin() throws ParseException {
        String email = unique("verify@example.com");
        register(email);
        String token = token(mail("verify-email", email));
        assertThat(api.post("/api/v1/auth/email/verify", Map.of("token", token), null))
                .hasStatusOk();
        assertThat(api.post("/api/v1/auth/email/verify", Map.of("token", token), null))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("auth.verificationTokenInvalid");
        JsonNode login = api.data(login(email, PASSWORD));
        assertThat(login.path("user").path("emailVerified").asBoolean()).isTrue();
        assertThat(SignedJWT.parse(login.path("accessToken").asString())
                        .getJWTClaimsSet()
                        .getBooleanClaim("email_verified"))
                .isTrue();
    }

    @Test
    void rejectsWrongPasswordAndUnknownEmailAlike() {
        String email = unique("login@example.com");
        register(email);
        for (MvcTestResult result :
                new MvcTestResult[] {login(email, "wrong password"), login(unique("nobody@example.com"), PASSWORD)}) {
            assertThat(result)
                    .hasStatus(401)
                    .bodyJson()
                    .extractingPath("$.errorKey")
                    .isEqualTo("auth.invalidCredentials");
        }
        assertThat(login(email, PASSWORD)).hasStatusOk();
    }

    @Test
    void rejectsDisabledAccountWithCorrectPassword() {
        String email = unique("disabled@example.com");
        register(email);
        jdbc.update("UPDATE users SET status = 'disabled' WHERE email = ?", email);
        assertThat(login(email, PASSWORD))
                .hasStatus(403)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("auth.accountDisabled");
    }

    @Test
    void issuesAccessTokenWithConventionClaims() throws ParseException {
        JsonNode data = api.data(register(unique("claims@example.com")));
        SignedJWT jwt = SignedJWT.parse(data.path("accessToken").asString());
        assertThat(jwt.getHeader().getAlgorithm().getName()).isEqualTo("EdDSA");
        assertThat(jwt.getHeader().getKeyID()).isNotBlank();
        var claims = jwt.getJWTClaimsSet();
        assertThat(claims.getIssuer()).isEqualTo("https://auth.test");
        assertThat(claims.getAudience()).containsExactly("template-test");
        assertThat(claims.getSubject()).isEqualTo(data.path("user").path("id").asString());
        assertThat(claims.getStringListClaim("roles")).containsExactly("user");
        assertThat(claims.getLongClaim("auth_time")).isPositive();
        assertThat(claims.getJWTID()).isNotBlank();
        assertThat(claims.getStringClaim("sid")).isNotBlank();
        JsonNode jwks = api.body(api.get("/.well-known/jwks.json", null));
        assertThat(jwks.path("keys").get(0).path("kid").asString())
                .isEqualTo(jwt.getHeader().getKeyID());
        assertThat(jwks.path("keys").get(0).path("crv").asString()).isEqualTo("Ed25519");
        assertThat(api.get("/.well-known/jwks.json", null).getResponse().getHeader(HttpHeaders.CACHE_CONTROL))
                .isEqualTo("max-age=300");
    }

    @Test
    void rotatesRefreshTokenAndReplaysWithinGracePeriod() throws ParseException {
        JsonNode first = api.data(register(unique("refresh@example.com")));
        String refresh = first.path("refreshToken").asString();
        MvcTestResult rotated = refresh(refresh);
        assertThat(rotated).hasStatusOk();
        JsonNode second = api.data(rotated);
        assertThat(second.path("refreshToken").asString()).isNotEqualTo(refresh);
        assertThat(second.path("user").path("email").asString())
                .isEqualTo(first.path("user").path("email").asString());
        assertThat(SignedJWT.parse(second.path("accessToken").asString())
                        .getJWTClaimsSet()
                        .getLongClaim("auth_time"))
                .isEqualTo(SignedJWT.parse(first.path("accessToken").asString())
                        .getJWTClaimsSet()
                        .getLongClaim("auth_time"));
        JsonNode replayed = api.data(refresh(refresh));
        assertThat(replayed.path("refreshToken").asString())
                .isEqualTo(second.path("refreshToken").asString());
        assertThat(replayed.path("accessToken").asString())
                .isEqualTo(second.path("accessToken").asString());
        assertThat(refresh(second.path("refreshToken").asString())).hasStatusOk();
    }

    @Test
    void revokesSessionWhenRotatedRefreshTokenIsReusedAfterGracePeriod() {
        JsonNode first = api.data(register(unique("reuse@example.com")));
        String refresh = first.path("refreshToken").asString();
        JsonNode second = api.data(refresh(refresh));
        jdbc.update(
                "UPDATE refresh_tokens SET rotated_at = rotated_at - interval '31 seconds'"
                        + " WHERE token_hash = sha256(convert_to(?, 'UTF8'))",
                refresh);
        assertThat(refresh(refresh))
                .hasStatus(401)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("auth.refreshTokenReused");
        assertThat(refresh(second.path("refreshToken").asString()))
                .hasStatus(401)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("auth.refreshTokenInvalid");
        assertThat(api.get("/api/v1/me/sessions", second.path("accessToken").asString()))
                .hasStatus(401)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("common.unauthorized");
    }

    @Test
    void issuesSinglePairForConcurrentRefreshOfSameToken() throws Exception {
        String refresh = api.data(register(unique("concurrent@example.com")))
                .path("refreshToken")
                .asString();
        List<Callable<String>> calls = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Api client = new Api(mvc, json);
            calls.add(() -> client.data(client.post("/api/v1/auth/refresh", Map.of("refreshToken", refresh), null))
                    .path("refreshToken")
                    .asString());
        }
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Set<String> issued = new HashSet<>();
            for (Future<String> result : executor.invokeAll(calls)) {
                issued.add(result.get());
            }
            assertThat(issued).hasSize(1).doesNotContain("", refresh);
        }
    }

    @Test
    void rejectsRefreshAfterSessionExpires() throws ParseException {
        JsonNode data = api.data(register(unique("expired@example.com")));
        String sid = SignedJWT.parse(data.path("accessToken").asString())
                .getJWTClaimsSet()
                .getStringClaim("sid");
        jdbc.update("UPDATE sessions SET expires_at = now() - interval '1 second' WHERE id = ?::uuid", sid);
        assertThat(refresh(data.path("refreshToken").asString()))
                .hasStatus(401)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("auth.refreshTokenInvalid");
    }

    @Test
    void limitsRefreshPerSessionAcrossClientIps() {
        String refresh = api.data(register(unique("refresh-limit@example.com")))
                .path("refreshToken")
                .asString();
        for (int i = 0; i < 10; i++) {
            Api client = new Api(mvc, json);
            assertThat(client.post("/api/v1/auth/refresh", Map.of("refreshToken", refresh), null))
                    .hasStatusOk();
        }
        assertThat(new Api(mvc, json).post("/api/v1/auth/refresh", Map.of("refreshToken", refresh), null))
                .hasStatus(429)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("common.tooManyRequests");
    }

    @Test
    void limitsFailedLoginsPerAccountAndClearsOnSuccess() {
        String email = unique("brute@example.com");
        register(email);
        for (int i = 0; i < 4; i++) {
            assertThat(login(email, "wrong password")).hasStatus(401);
        }
        assertThat(login(email, PASSWORD)).hasStatusOk();
        Api other = new Api(mvc, json);
        for (int i = 0; i < 5; i++) {
            assertThat(other.post(
                            "/api/v1/auth/email/login", Map.of("email", email, "password", "wrong password"), null))
                    .hasStatus(401);
        }
        MvcTestResult limited =
                other.post("/api/v1/auth/email/login", Map.of("email", email, "password", PASSWORD), null);
        assertThat(limited)
                .hasStatus(429)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("common.tooManyRequests");
        assertThat(limited.getResponse().getHeader(HttpHeaders.RETRY_AFTER)).isNotBlank();
    }

    @Test
    void limitsPasswordResetMailsPerAccount() {
        String email = unique("mail-limit@example.com");
        register(email);
        for (int i = 0; i < 2; i++) {
            assertThat(api.post("/api/v1/auth/password/forgot", Map.of("email", email), null))
                    .hasStatus(202);
        }
        assertThat(new Api(mvc, json).post("/api/v1/auth/password/forgot", Map.of("email", email), null))
                .hasStatus(429);
    }

    @Test
    void rejectsUnknownRefreshToken() {
        assertThat(refresh("not-a-token"))
                .hasStatus(401)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("auth.refreshTokenInvalid");
    }

    @Test
    void logsOutCurrentSessionOnly() {
        String email = unique("logout@example.com");
        JsonNode first = api.data(register(email));
        JsonNode second = api.data(login(email, PASSWORD));
        String access = first.path("accessToken").asString();
        JsonNode sessions = api.data(api.get("/api/v1/me/sessions", access));
        assertThat(sessions).hasSize(2);
        assertThat(sessions.findValues("current").stream().map(JsonNode::asBoolean))
                .containsExactlyInAnyOrder(true, false);
        assertThat(api.post("/api/v1/auth/logout", null, access)).hasStatusOk();
        assertThat(api.get("/api/v1/me/sessions", access)).hasStatus(401);
        assertThat(refresh(first.path("refreshToken").asString())).hasStatus(401);
        JsonNode remaining = api.data(
                api.get("/api/v1/me/sessions", second.path("accessToken").asString()));
        assertThat(remaining).hasSize(1);
        assertThat(remaining.get(0).path("current").asBoolean()).isTrue();
    }

    @Test
    void revokesOtherSessionsAndSingleSession() {
        String email = unique("devices@example.com");
        JsonNode first = api.data(register(email));
        JsonNode second = api.data(login(email, PASSWORD));
        JsonNode third = api.data(login(email, PASSWORD));
        String access = first.path("accessToken").asString();
        assertThat(api.delete("/api/v1/me/sessions/" + UUID.randomUUID(), access))
                .hasStatus(404)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("auth.sessionNotFound");
        String thirdSession = api.data(
                        api.get("/api/v1/me/sessions", third.path("accessToken").asString()))
                .valueStream()
                .filter(session -> session.path("current").asBoolean())
                .map(session -> session.path("id").asString())
                .findFirst()
                .orElseThrow();
        assertThat(api.delete("/api/v1/me/sessions/" + thirdSession, access)).hasStatusOk();
        assertThat(api.get("/api/v1/me/sessions", third.path("accessToken").asString()))
                .hasStatus(401);
        assertThat(api.post("/api/v1/me/sessions/revoke-others", null, access)).hasStatusOk();
        assertThat(api.get("/api/v1/me/sessions", second.path("accessToken").asString()))
                .hasStatus(401);
        assertThat(api.data(api.get("/api/v1/me/sessions", access))).hasSize(1);
    }

    @Test
    void resetsPasswordAndRevokesAllSessions() {
        String email = unique("forgot@example.com");
        String access = api.data(register(email)).path("accessToken").asString();
        assertThat(api.post("/api/v1/auth/password/forgot", Map.of("email", unique("ghost@example.com")), null))
                .hasStatus(202);
        assertThat(api.post("/api/v1/auth/password/forgot", Map.of("email", email.toUpperCase(Locale.ROOT)), null))
                .hasStatus(202);
        String token = token(mail("reset-password", email));
        assertThat(api.post("/api/v1/auth/password/reset", Map.of("token", token, "password", "short"), null))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0].rule")
                .isEqualTo("minLength");
        assertThat(api.post("/api/v1/auth/password/reset", Map.of("token", token, "password", "new password 1"), null))
                .hasStatusOk();
        assertThat(api.get("/api/v1/me/sessions", access)).hasStatus(401);
        assertThat(login(email, PASSWORD)).hasStatus(401);
        assertThat(login(email, "new password 1")).hasStatusOk();
        assertThat(api.post("/api/v1/auth/password/reset", Map.of("token", token, "password", "another one"), null))
                .hasStatus(422);
    }

    @Test
    void resendsVerificationMailToAuthenticatedUser() {
        String email = unique("resend@example.com");
        String access = api.data(register(email)).path("accessToken").asString();
        assertThat(api.post("/api/v1/auth/email/verify/resend", null, null)).hasStatus(401);
        assertThat(api.post("/api/v1/auth/email/verify/resend", null, access)).hasStatus(202);
        assertThat(events.stream(MailOutbox.MailRequested.class)
                        .filter(event -> event.message().to().equals(email)))
                .hasSize(2);
    }

    @Test
    void logsInWithSmsCodeAndRegistersNewPhone() {
        String phone =
                "138" + String.format("%08d", Math.floorMod(UUID.randomUUID().hashCode(), 100_000_000));
        assertThat(api.post("/api/v1/auth/sms/send", Map.of("phone", phone, "scene", "login"), null))
                .hasStatus(202);
        assertThat(api.post("/api/v1/auth/sms/send", Map.of("phone", phone, "scene", "login"), null))
                .hasStatus(429)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("auth.sendTooFrequent");
        assertThat(api.post("/api/v1/auth/sms/login", Map.of("phone", phone, "code", "000000"), null))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("auth.verificationCodeInvalid");
        MvcTestResult login =
                api.post("/api/v1/auth/sms/login", Map.of("phone", phone, "code", SmsCodes.MOCK_CODE), null);
        assertThat(login).hasStatusOk();
        JsonNode user = api.data(login).path("user");
        assertThat(user.path("phone").asString()).isEqualTo("+86" + phone);
        assertThat(user.path("hasPassword").asBoolean()).isFalse();
        assertThat(api.post("/api/v1/auth/sms/login", Map.of("phone", phone, "code", SmsCodes.MOCK_CODE), null))
                .hasStatus(422);
    }

    @Test
    void ignoresInvalidTokenForLoginCodeButRequiresValidTokenForBindPhoneCode() {
        String access = api.data(register(unique("bind@example.com")))
                .path("accessToken")
                .asString();
        assertThat(api.post("/api/v1/auth/sms/send", Map.of("phone", "+8613900000001", "scene", "login"), "not-a-jwt"))
                .hasStatus(202);
        assertThat(api.post(
                        "/api/v1/auth/sms/send", Map.of("phone", "+8613900000002", "scene", "bind_phone"), "not-a-jwt"))
                .hasStatus(401)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("common.unauthorized");
        assertThat(api.post("/api/v1/auth/sms/send", Map.of("phone", "+8613900000003", "scene", "bind_phone"), access))
                .hasStatus(202);
    }

    @Test
    void requiresAuthenticationForBindPhoneCode() {
        assertThat(api.post("/api/v1/auth/sms/send", Map.of("phone", "+8613900000000", "scene", "bind_phone"), null))
                .hasStatus(401);
        assertThat(api.post("/api/v1/auth/sms/send", Map.of("phone", "+8613900000000", "scene", "other"), null))
                .hasStatus(422)
                .bodyJson()
                .extractingPath("$.data.errors[0].rule")
                .isEqualTo("enum");
    }

    @Test
    void listsNoProvidersWithoutCredentials() {
        assertThat(api.get("/api/v1/auth/providers", null))
                .bodyJson()
                .extractingPath("$.data")
                .asArray()
                .isEmpty();
        assertThat(api.post("/api/v1/auth/providers/wechat_miniapp/login", Map.of("code", "x"), null))
                .hasStatus(404)
                .bodyJson()
                .extractingPath("$.errorKey")
                .isEqualTo("auth.providerDisabled");
    }

    private MvcTestResult register(String email) {
        return api.post("/api/v1/auth/email/register", Map.of("email", email, "password", PASSWORD), null);
    }

    private MvcTestResult login(String email, String password) {
        return api.post("/api/v1/auth/email/login", Map.of("email", email, "password", password), null);
    }

    private MvcTestResult refresh(String token) {
        return api.post("/api/v1/auth/refresh", Map.of("refreshToken", token), null);
    }

    private MailMessage mail(String template, String to) {
        return events.stream(MailOutbox.MailRequested.class)
                .map(MailOutbox.MailRequested::message)
                .filter(message ->
                        message.template().equals(template) && message.to().equalsIgnoreCase(to))
                .reduce((first, second) -> second)
                .orElseThrow();
    }

    private static String token(MailMessage message) {
        String link = String.valueOf(message.variables().get("link"));
        return link.substring(link.indexOf("token=") + "token=".length());
    }

    private static String unique(String email) {
        return UUID.randomUUID().toString().substring(0, 8) + "-" + email;
    }
}
