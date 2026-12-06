package tech.xingyunqi.template.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import tools.jackson.databind.json.JsonMapper;

class JwkSourcesTest {

    private static final Duration INTERVAL = Duration.ofSeconds(2);
    private static final KeyPair FIRST = generate();
    private static final KeyPair SECOND = generate();

    private final AtomicReference<String> jwks = new AtomicReference<>(jwks(FIRST));
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicInteger fetches = new AtomicInteger();
    private final HttpServer server = start();
    private final AuthProperties properties =
            new AuthProperties("https://issuer.test", "aud", null, List.of(), url(), null, null, List.of("EdDSA"), 2);
    private final JwtDecoder decoder = EdDsaJwtDecoders.create(
            JwkSources.remote(url(), INTERVAL),
            EdDsa.algorithms(List.of("EdDSA")),
            properties,
            new MemoryRevocationStore(Clock.systemUTC()),
            Clock.systemUTC());

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void refreshesOnUnknownKeyIdAtMostTwicePerInterval() throws InterruptedException {
        assertThat(decoder.decode(token(FIRST)).getSubject()).isNotBlank();
        assertThat(fetches).hasValue(1);

        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> decoder.decode(token(SECOND))).isInstanceOf(BadJwtException.class);
        }
        assertThat(fetches).hasValue(2);

        jwks.set(jwks(FIRST, SECOND));
        assertThatThrownBy(() -> decoder.decode(token(SECOND))).isInstanceOf(BadJwtException.class);
        assertThat(fetches).hasValue(2);

        Thread.sleep(INTERVAL.plusMillis(100).toMillis());
        assertThat(decoder.decode(token(SECOND)).getSubject()).isNotBlank();
        assertThat(fetches).hasValue(3);
        assertThat(decoder.decode(token(FIRST)).getSubject()).isNotBlank();
        assertThat(fetches).hasValue(3);
    }

    @Test
    void reportsUnreachableKeySetAsUnavailable() {
        server.stop(0);
        assertThatThrownBy(() -> decoder.decode(token(FIRST))).isInstanceOf(KeySetUnavailableException.class);
    }

    @Test
    void keepsReportingUnavailableUntilFirstSuccessfulFetch() throws InterruptedException {
        status.set(500);
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> decoder.decode(token(FIRST))).isInstanceOf(KeySetUnavailableException.class);
        }
        assertThat(fetches).hasValue(2);

        status.set(200);
        Thread.sleep(INTERVAL.plusMillis(100).toMillis());
        assertThat(decoder.decode(token(FIRST)).getSubject()).isNotBlank();
    }

    private String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/jwks";
    }

    private HttpServer start() {
        try {
            HttpServer http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            http.createContext("/jwks", exchange -> {
                fetches.incrementAndGet();
                byte[] body = jwks.get().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status.get(), body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            http.start();
            return http;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String jwks(KeyPair... pairs) {
        List<Map<String, String>> keys = java.util.Arrays.stream(pairs)
                .map(pair -> Ed25519Keys.jwk(Ed25519Keys.raw(pair.getPublic())))
                .toList();
        return JsonMapper.builder().build().writeValueAsString(Map.of("keys", keys));
    }

    private static String token(KeyPair keys) {
        Instant now = Instant.now();
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.EdDSA)
                        .keyID(Ed25519Keys.kid(Ed25519Keys.raw(keys.getPublic())))
                        .build(),
                new JWTClaimsSet.Builder()
                        .issuer("https://issuer.test")
                        .audience("aud")
                        .subject(UUID.randomUUID().toString())
                        .claim("sid", UUID.randomUUID().toString())
                        .issueTime(Date.from(now))
                        .expirationTime(Date.from(now.plusSeconds(600)))
                        .build());
        try {
            jwt.sign(new EdDsa.Signer(keys.getPrivate()));
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
        return jwt.serialize();
    }

    private static KeyPair generate() {
        try {
            return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
