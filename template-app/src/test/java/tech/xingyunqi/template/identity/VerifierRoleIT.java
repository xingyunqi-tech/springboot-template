package tech.xingyunqi.template.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import tech.xingyunqi.template.TemplateApplication;
import tech.xingyunqi.template.cli.AppRole;
import tech.xingyunqi.template.mail.MailOutbox;
import tech.xingyunqi.template.platform.identity.UserDeletedHandler;
import tech.xingyunqi.template.platform.security.Ed25519Keys;
import tech.xingyunqi.template.platform.security.EdDsa;
import tech.xingyunqi.template.support.Accounts;
import tech.xingyunqi.template.support.Api;
import tech.xingyunqi.template.support.AppTest;
import tech.xingyunqi.template.support.Images;
import tech.xingyunqi.template.support.StubServer;
import tech.xingyunqi.template.support.TestInfrastructure;
import tech.xingyunqi.template.support.TestKeys;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@AppTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class VerifierRoleIT {

    private static final String SCHEMA = "tenant";
    private static final List<String> IDENTITY_PACKAGES = List.of("auth", "users", "sessions", "rbac").stream()
            .map(name -> TemplateApplication.class.getPackageName() + "." + name + ".")
            .toList();

    @Autowired
    MockMvcTester mvc;

    @Autowired
    JsonMapper json;

    @Autowired
    JdbcTemplate jdbc;

    Api issuer;
    StubServer jwksServer;
    AtomicReference<String> jwks = new AtomicReference<>();
    ConfigurableApplicationContext verifier;
    RestClient http;
    String[] properties;

    @BeforeAll
    void start() {
        issuer = new Api(mvc, json);
        jwks.set(issuer.text(issuer.get("/.well-known/jwks.json", null)));
        jwksServer = new StubServer();
        jwksServer.on("/jwks", request -> new StubServer.Reply(200, jwks.get()));

        String database = TestInfrastructure.createEmptyDatabase();
        properties = new String[] {
            "test.infrastructure=false",
            "DATABASE_URL=" + TestInfrastructure.databaseUrl(database),
            "REDIS_URL=" + TestInfrastructure.redisUrl(),
            "DATABASE_SCHEMA=" + SCHEMA,
            "AUTH_JWKS_URL=" + jwksServer.url() + "/jwks",
            "APP_PORT=0"
        };
        new SpringApplicationBuilder(TemplateApplication.class)
                .properties(properties)
                .properties(AppRole.PROPERTY + "=migrate")
                .run()
                .close();
        verifier = new SpringApplicationBuilder(TemplateApplication.class)
                .properties(properties)
                .run();
        http = RestClient.builder()
                .baseUrl("http://127.0.0.1:" + verifier.getEnvironment().getProperty("local.server.port"))
                .defaultStatusHandler(status -> true, (request, response) -> {})
                .build();
    }

    @AfterAll
    void stop() {
        if (verifier != null) {
            verifier.close();
        }
        if (jwksServer != null) {
            jwksServer.close();
        }
    }

    @Test
    void acceptsIssuerTokensFetchedThroughJwksUrl() {
        Accounts.Account account = register("verifier");
        ResponseEntity<String> missing = get("/api/v1/files/" + UUID.randomUUID(), account.accessToken());
        assertThat(missing.getStatusCode().value()).isEqualTo(404);
        assertThat(body(missing).path("errorKey").asString()).isEqualTo("common.notFound");
        assertThat(jwksServer.requests()).isNotEmpty();
    }

    @Test
    void rejectsAnonymousAndMalformedTokens() {
        ResponseEntity<String> anonymous = get("/api/v1/files/" + UUID.randomUUID(), null);
        assertThat(anonymous.getStatusCode().value()).isEqualTo(401);
        ResponseEntity<String> garbage = get("/api/v1/files/" + UUID.randomUUID(), "not-a-jwt");
        assertThat(garbage.getStatusCode().value()).isEqualTo(401);
        assertThat(garbage.getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE))
                .isEqualTo("Bearer error=\"invalid_token\"");
    }

    @Test
    void rejectsTokenSignedByUnknownKeyWithoutRefetchStorm() {
        String path = "/api/v1/files/" + UUID.randomUUID();
        assertThat(get(path, register("known").accessToken()).getStatusCode().value())
                .isEqualTo(404);
        int fetches = jwksServer.requests().size();
        String foreign = foreignToken();
        for (int i = 0; i < 5; i++) {
            ResponseEntity<String> response = get(path, foreign);
            assertThat(response.getStatusCode().value()).isEqualTo(401);
            assertThat(response.getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE))
                    .isEqualTo("Bearer error=\"invalid_token\"");
        }
        assertThat(jwksServer.requests().size() - fetches).isLessThanOrEqualTo(2);
    }

    @Test
    void reportsUnreachableJwksAs503() {
        String token = register("outage").accessToken();
        String[] outage = properties.clone();
        for (int i = 0; i < outage.length; i++) {
            if (outage[i].startsWith("AUTH_JWKS_URL=")) {
                outage[i] = "AUTH_JWKS_URL=http://127.0.0.1:1/jwks";
            }
        }
        try (ConfigurableApplicationContext down = new SpringApplicationBuilder(TemplateApplication.class)
                .properties(outage)
                .run()) {
            ResponseEntity<String> response = RestClient.builder()
                    .baseUrl("http://127.0.0.1:" + down.getEnvironment().getProperty("local.server.port"))
                    .defaultStatusHandler(status -> true, (request, reply) -> {})
                    .build()
                    .get()
                    .uri("/api/v1/files/" + UUID.randomUUID())
                    .headers(headers -> headers.setBearerAuth(token))
                    .retrieve()
                    .toEntity(String.class);
            assertThat(response.getStatusCode().value()).isEqualTo(503);
            assertThat(body(response).path("errorKey").asString()).isEqualTo("common.serviceUnavailable");
            assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("1");
            assertThat(response.getHeaders().containsHeader(HttpHeaders.WWW_AUTHENTICATE))
                    .isFalse();
        }
    }

    @Test
    void honoursRevocationWrittenByIssuer() {
        Accounts.Account account = register("revoked");
        String path = "/api/v1/files/" + UUID.randomUUID();
        assertThat(get(path, account.accessToken()).getStatusCode().value()).isEqualTo(404);
        assertThat(issuer.post("/api/v1/auth/logout", null, account.accessToken()))
                .hasStatusOk();
        ResponseEntity<String> revoked = get(path, account.accessToken());
        assertThat(revoked.getStatusCode().value()).isEqualTo(401);
        assertThat(body(revoked).path("errorKey").asString()).isEqualTo("common.unauthorized");
    }

    @Test
    void doesNotMountIdentityEndpointsOrBeans() {
        Accounts.Account account = register("unmounted");
        assertThat(post("/api/v1/auth/email/login", "{\"email\":\"a@example.com\",\"password\":\"x\"}")
                        .getStatusCode()
                        .value())
                .isEqualTo(404);
        assertThat(get("/api/v1/me", account.accessToken()).getStatusCode().value())
                .isEqualTo(404);
        assertThat(get("/api/v1/me/sessions", account.accessToken())
                        .getStatusCode()
                        .value())
                .isEqualTo(404);
        assertThat(get("/api/v1/roles", account.accessToken()).getStatusCode().value())
                .isEqualTo(404);
        assertThat(get("/.well-known/jwks.json", null).getStatusCode().value()).isEqualTo(404);

        List<String> identityBeans = Arrays.stream(verifier.getBeanDefinitionNames())
                .map(name -> verifier.getBeanFactory().getType(name))
                .filter(type -> type != null)
                .map(Class::getName)
                .filter(type -> IDENTITY_PACKAGES.stream().anyMatch(type::startsWith))
                .toList();
        assertThat(identityBeans).isEmpty();
        assertThat(verifier.getBeanNamesForType(MailOutbox.class)).isEmpty();
    }

    @Test
    void migratesOnlyCommonTablesIntoConfiguredSchema() {
        List<String> tables = verifier.getBean(JdbcTemplate.class)
                .queryForList(
                        "SELECT schemaname || '.' || tablename FROM pg_tables"
                                + " WHERE schemaname NOT IN ('pg_catalog', 'information_schema')"
                                + " AND tablename NOT LIKE 'jobrunr%'",
                        String.class);
        assertThat(tables)
                .allMatch(table -> table.startsWith(SCHEMA + "."))
                .contains("tenant.audit_logs", "tenant.files", "tenant.flyway_schema_history", "tenant.todos")
                .doesNotContain(
                        "tenant.users",
                        "tenant.user_roles",
                        "tenant.user_identities",
                        "tenant.sessions",
                        "tenant.refresh_tokens",
                        "tenant.one_time_tokens");
    }

    @Test
    void deletesUserDataOnUserDeletedEvent() {
        Accounts.Account account = register("deleted");
        ResponseEntity<String> uploaded = upload(account.accessToken());
        assertThat(uploaded.getStatusCode().value()).isEqualTo(201);
        String fileId = body(uploaded).path("data").path("id").asString();
        assertThat(get("/api/v1/files/" + fileId, account.accessToken())
                        .getStatusCode()
                        .value())
                .isEqualTo(200);

        ResponseEntity<String> todo = http.post()
                .uri("/api/v1/todos")
                .contentType(MediaType.APPLICATION_JSON)
                .headers(headers -> headers.setBearerAuth(account.accessToken()))
                .body("{\"title\":\"verifier todo\"}")
                .retrieve()
                .toEntity(String.class);
        assertThat(todo.getStatusCode().value()).isEqualTo(201);
        String todoId = body(todo).path("data").path("id").asString();

        boolean handled = verifier.getBean(UserDeletedHandler.class)
                .handle("{\"specversion\":\"1.0\",\"id\":\"" + UUID.randomUUID()
                        + "\",\"source\":\"urn:service:auth\",\"type\":\"user.deleted\","
                        + "\"datacontenttype\":\"application/json\",\"data\":{\"userId\":\"" + account.id() + "\"}}");

        assertThat(handled).isTrue();
        assertThat(get("/api/v1/files/" + fileId, account.accessToken())
                        .getStatusCode()
                        .value())
                .isEqualTo(404);
        assertThat(get("/api/v1/todos/" + todoId, account.accessToken())
                        .getStatusCode()
                        .value())
                .isEqualTo(404);
    }

    private static String foreignToken() {
        try {
            KeyPair keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            Instant now = Instant.now();
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.EdDSA)
                            .keyID(Ed25519Keys.kid(Ed25519Keys.raw(keys.getPublic())))
                            .build(),
                    new JWTClaimsSet.Builder()
                            .issuer(TestKeys.ISSUER)
                            .audience(TestKeys.AUDIENCE)
                            .subject(UUID.randomUUID().toString())
                            .claim("sid", UUID.randomUUID().toString())
                            .claim("roles", List.of("user"))
                            .claim("email_verified", true)
                            .claim("auth_time", now.getEpochSecond())
                            .issueTime(Date.from(now))
                            .expirationTime(Date.from(now.plusSeconds(600)))
                            .build());
            jwt.sign(new EdDsa.Signer(keys.getPrivate()));
            return jwt.serialize();
        } catch (GeneralSecurityException | JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private Accounts.Account register(String name) {
        return new Accounts(new Api(mvc, json), jdbc).register(name);
    }

    private ResponseEntity<String> get(String path, String token) {
        return http.get()
                .uri(path)
                .headers(headers -> {
                    if (token != null) {
                        headers.setBearerAuth(token);
                    }
                })
                .retrieve()
                .toEntity(String.class);
    }

    private ResponseEntity<String> post(String path, String body) {
        return http.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toEntity(String.class);
    }

    private ResponseEntity<String> upload(String token) {
        MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
        parts.add("purpose", "avatar");
        parts.add("file", new ByteArrayResource(Images.png(1024)) {
            @Override
            public String getFilename() {
                return "avatar.png";
            }
        });
        return http.post()
                .uri("/api/v1/files")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .headers(headers -> headers.setBearerAuth(token))
                .body(parts)
                .retrieve()
                .toEntity(String.class);
    }

    private JsonNode body(ResponseEntity<String> response) {
        return json.readTree(response.getBody() == null ? "{}" : response.getBody());
    }
}
