package tech.xingyunqi.template.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.platform.security.password.PasswordHashing;

class SecurityUnitTest {

    @Test
    void grantsPlatformPermissionsToAdminAndPrivatePermissionsAsDeclared() {
        PermissionRegistry registry = new PermissionRegistry(List.of(() -> List.of(
                new Permissions.Grant("todo:read", Set.of(Role.USER)), new Permissions.Grant("todo:write", Set.of()))));
        assertThat(registry.permissionsOf(Role.ADMIN))
                .containsAll(Permissions.PLATFORM)
                .contains("todo:write");
        assertThat(registry.permissionsOf(Role.USER)).containsExactly("todo:read");
        assertThatThrownBy(() ->
                        new PermissionRegistry(List.of(() -> List.of(new Permissions.Grant("user:read", Set.of())))))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new Permissions.Grant("Todo", Set.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void convertsClaimsToUserAndAuthorities() {
        Jwt jwt = Jwt.withTokenValue("t")
                .header("alg", "EdDSA")
                .subject("018f2a4e-0000-7000-8000-000000000001")
                .claim("sid", "s1")
                .claim("roles", List.of("admin", "unknown"))
                .claim("email_verified", true)
                .claim("auth_time", Instant.parse("2026-01-01T00:00:00Z"))
                .build();
        AccessTokenAuthentication authentication =
                new AccessTokenConverter(new PermissionRegistry(List.of())).convert(jwt);
        assertThat(authentication.user().roles()).containsExactly(Role.ADMIN);
        assertThat(authentication.user().emailVerified()).isTrue();
        assertThat(authentication.user().authTime()).isEqualTo(Instant.parse("2026-01-01T00:00:00Z"));
        assertThat(authentication.getAuthorities())
                .extracting(Object::toString)
                .contains("ROLE_admin", "user:read", "audit:read");
    }

    @Test
    void mapsOptionalAuthenticationFailuresToErrorCodes() {
        assertThat(PublicAwareBearerTokenResolver.failure(new KeySetUnavailableException(new IllegalStateException()))
                        .errorCode())
                .isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
        assertThat(PublicAwareBearerTokenResolver.failure(
                                new RevocationCheckUnavailableException(new IllegalStateException()))
                        .retryAfterSeconds())
                .isEqualTo(1L);
        assertThat(PublicAwareBearerTokenResolver.failure(new BadJwtException("bad"))
                        .errorCode())
                .isEqualTo(ErrorCode.UNAUTHORIZED);
    }

    @Test
    void storesRevocationsUntilTtlExpires() {
        MutableClock clock = new MutableClock();
        MemoryRevocationStore store = new MemoryRevocationStore(clock);
        store.revoke("s1", Duration.ofMinutes(16));
        assertThat(store.isRevoked("s1")).isTrue();
        assertThat(store.isRevoked("s2")).isFalse();
        clock.advance(Duration.ofMinutes(17));
        assertThat(store.isRevoked("s1")).isFalse();
    }

    @Test
    void hashesPasswordsWithArgon2idAndDetectsParameterChanges() {
        PasswordHashing hashing = new PasswordHashing(1);
        String hash = hashing.hash("correct horse");
        assertThat(hash).startsWith("$argon2id$v=19$m=19456,t=2,p=1$");
        assertThat(hashing.matches("correct horse", hash)).isTrue();
        assertThat(hashing.matches("wrong", hash)).isFalse();
        assertThat(hashing.matches("anything", null)).isFalse();
        assertThat(hashing.needsRehash(hash)).isFalse();
        assertThat(hashing.needsRehash(hash.replace("p=1", "p=2"))).isTrue();
        assertThat(hashing.needsRehash(hash.replace("m=19456", "m=65536"))).isTrue();
        assertThat(hashing.needsRehash("$2a$10$abcdefghijklmnopqrstuv")).isTrue();
        assertThatThrownBy(() -> new PasswordHashing(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void validatesAuthProperties() {
        assertThat(properties("key", null).role()).isEqualTo(AuthRole.ISSUER);
        assertThat(properties(null, "https://issuer.test/.well-known/jwks.json").role())
                .isEqualTo(AuthRole.VERIFIER);
        assertThatThrownBy(() -> properties(null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> properties("key", "https://x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AuthProperties("i", "a", "key", List.of(), null, null, null, List.of("RS256"), 2))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(properties("key", null).revocationTtl()).isEqualTo(Duration.ofMinutes(16));
    }

    @Test
    void publishesJwkWithRfc7638ThumbprintAsKid() {
        byte[] publicKey = java.util.Base64.getUrlDecoder().decode("11qYAYKxCrfVS_7TyWQHOg7hcvPapiMlrwIaaPcHURo");
        Map<String, String> jwk = Ed25519Keys.jwk(publicKey);
        assertThat(jwk)
                .containsEntry("kty", "OKP")
                .containsEntry("crv", "Ed25519")
                .containsEntry("x", "11qYAYKxCrfVS_7TyWQHOg7hcvPapiMlrwIaaPcHURo")
                .containsEntry("kid", "kPrK_qmxVWaYVA9wwBF6Iuo3vVzz7TxHCTwXBygrS4k");
    }

    private static AuthProperties properties(String signingKey, String jwksUrl) {
        return new AuthProperties(
                "i", "a", signingKey, List.of(), jwksUrl, Duration.ofMinutes(15), null, List.of("EdDSA"), 2);
    }

    private static final class MutableClock extends Clock {

        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
