package tech.xingyunqi.template.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;

class EdDsaJwtDecoderTest {

    private static final Instant NOW = Instant.parse("2026-06-01T00:00:00Z");
    private static final KeyPair KEYS = generate();
    private static final KeyPair OTHER = generate();
    private static final String KID = Ed25519Keys.kid(Ed25519Keys.raw(KEYS.getPublic()));

    private final MemoryRevocationStore revocations = new MemoryRevocationStore(Clock.systemUTC());
    private final AuthProperties properties = new AuthProperties(
            "https://issuer.test", "aud", "unused", List.of(), null, null, null, List.of("EdDSA"), 2);

    private JwtDecoder decoder(Instant now) {
        return EdDsaJwtDecoders.create(
                JwkSources.local(List.of(Ed25519Keys.raw(KEYS.getPublic()))),
                EdDsa.algorithms(List.of("EdDSA")),
                properties,
                revocations,
                Clock.fixed(now, ZoneOffset.UTC));
    }

    private static JWTClaimsSet.Builder claims() {
        return new JWTClaimsSet.Builder()
                .issuer("https://issuer.test")
                .audience("aud")
                .subject(UUID.randomUUID().toString())
                .claim("sid", "session-1")
                .issueTime(Date.from(NOW.minusSeconds(60)))
                .expirationTime(Date.from(NOW.plusSeconds(840)));
    }

    private static String token(JWSHeader header, JWTClaimsSet claims, JWSSigner signer) {
        SignedJWT jwt = new SignedJWT(header, claims);
        try {
            jwt.sign(signer);
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
        return jwt.serialize();
    }

    private static String token(UnaryOperator<JWTClaimsSet.Builder> customize) {
        return token(
                new JWSHeader.Builder(JWSAlgorithm.EdDSA).keyID(KID).build(),
                customize.apply(claims()).build(),
                new EdDsa.Signer(KEYS.getPrivate()));
    }

    @Test
    void decodesValidToken() {
        Jwt jwt = decoder(NOW).decode(token(UnaryOperator.identity()));
        assertThat(jwt.getClaimAsString("sid")).isEqualTo("session-1");
    }

    @Test
    void rejectsNonEdDsaAlgorithms() throws JOSEException {
        String hs256 = token(
                new JWSHeader.Builder(JWSAlgorithm.HS256).keyID(KID).build(),
                claims().build(),
                new MACSigner("0123456789abcdef0123456789abcdef"));
        assertThatThrownBy(() -> decoder(NOW).decode(hs256)).isInstanceOf(BadJwtException.class);
    }

    @Test
    void rejectsMissingAndUnknownKeyIds() {
        String noKid = token(
                new JWSHeader.Builder(JWSAlgorithm.EdDSA).build(),
                claims().build(),
                new EdDsa.Signer(KEYS.getPrivate()));
        assertThatThrownBy(() -> decoder(NOW).decode(noKid)).isInstanceOf(BadJwtException.class);
        String unknown = token(
                new JWSHeader.Builder(JWSAlgorithm.EdDSA)
                        .keyID(Ed25519Keys.kid(Ed25519Keys.raw(OTHER.getPublic())))
                        .build(),
                claims().build(),
                new EdDsa.Signer(OTHER.getPrivate()));
        assertThatThrownBy(() -> decoder(NOW).decode(unknown)).isInstanceOf(BadJwtException.class);
    }

    @Test
    void rejectsSignatureFromAnotherKeyUnderKnownKid() {
        String forged = token(
                new JWSHeader.Builder(JWSAlgorithm.EdDSA).keyID(KID).build(),
                claims().build(),
                new EdDsa.Signer(OTHER.getPrivate()));
        assertThatThrownBy(() -> decoder(NOW).decode(forged)).isInstanceOf(BadJwtException.class);
    }

    @Test
    void rejectsCriticalHeaders() {
        String critical = token(
                new JWSHeader.Builder(JWSAlgorithm.EdDSA)
                        .keyID(KID)
                        .criticalParams(Set.of("exp"))
                        .build(),
                claims().build(),
                new EdDsa.Signer(KEYS.getPrivate()));
        assertThatThrownBy(() -> decoder(NOW).decode(critical)).isInstanceOf(BadJwtException.class);
    }

    @Test
    void allowsThirtySecondsOfClockSkew() {
        String token = token(UnaryOperator.identity());
        Instant expiry = NOW.plusSeconds(840);
        assertThat(decoder(expiry.plusSeconds(30)).decode(token)).isNotNull();
        assertThatThrownBy(() -> decoder(expiry.plusSeconds(31)).decode(token))
                .isInstanceOfSatisfying(
                        JwtValidationException.class,
                        error ->
                                assertThat(SecurityErrorHandlers.expired(error)).isTrue());
        String future = token(builder -> builder.notBeforeTime(Date.from(NOW.plusSeconds(31))));
        assertThatThrownBy(() -> decoder(NOW).decode(future)).isInstanceOf(JwtValidationException.class);
        assertThat(decoder(NOW.plus(Duration.ofSeconds(1))).decode(future(NOW.plusSeconds(30))))
                .isNotNull();
    }

    private static String future(Instant notBefore) {
        return token(builder -> builder.notBeforeTime(Date.from(notBefore)));
    }

    @Test
    void reportsExpiredOnlyWhenExpiryIsTheOnlyProblem() {
        String expiredWrongIssuer = token(builder -> builder.issuer("https://evil.test"));
        assertThatThrownBy(() -> decoder(NOW.plusSeconds(3600)).decode(expiredWrongIssuer))
                .isInstanceOfSatisfying(
                        JwtValidationException.class,
                        error ->
                                assertThat(SecurityErrorHandlers.expired(error)).isFalse());
    }

    @Test
    void rejectsWrongIssuerAudienceAndMissingClaims() {
        assertThatThrownBy(() -> decoder(NOW).decode(token(builder -> builder.issuer("https://evil.test"))))
                .isInstanceOf(JwtValidationException.class);
        assertThatThrownBy(() -> decoder(NOW).decode(token(builder -> builder.audience("other"))))
                .isInstanceOf(JwtValidationException.class);
        assertThatThrownBy(() -> decoder(NOW).decode(token(builder -> builder.claim("sid", null))))
                .isInstanceOf(JwtValidationException.class);
        assertThatThrownBy(() -> decoder(NOW).decode(token(builder -> builder.expirationTime(null))))
                .isInstanceOf(JwtValidationException.class);
    }

    @Test
    void rejectsRevokedSessions() {
        String token = token(UnaryOperator.identity());
        revocations.revoke("session-1", Duration.ofMinutes(16));
        assertThatThrownBy(() -> decoder(NOW).decode(token)).isInstanceOf(JwtValidationException.class);
    }

    @Test
    void reportsRevocationStoreFailureAsUnavailable() {
        JwtDecoder failing = EdDsaJwtDecoders.create(
                JwkSources.local(List.of(Ed25519Keys.raw(KEYS.getPublic()))),
                EdDsa.algorithms(List.of("EdDSA")),
                properties,
                new RevocationStore() {
                    @Override
                    public boolean isRevoked(String sessionId) {
                        throw new RevocationCheckUnavailableException(new IllegalStateException("down"));
                    }

                    @Override
                    public void revoke(String sessionId, Duration ttl) {}
                },
                Clock.fixed(NOW, ZoneOffset.UTC));
        assertThatThrownBy(() -> failing.decode(token(UnaryOperator.identity())))
                .satisfies(error -> assertThat(
                                SecurityErrorHandlers.causedBy(error, RevocationCheckUnavailableException.class))
                        .isTrue());
    }

    private static KeyPair generate() {
        try {
            return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
