package tech.xingyunqi.template.platform.security;

import java.time.Duration;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** 约定 §5.1、§9 令牌配置与 {@code PASSWORD_HASH_CONCURRENCY}；{@code AUTH_SIGNING_KEY} 与 {@code AUTH_JWKS_URL} 恰好设置一个。 */
@ConfigurationProperties("app.auth")
public record AuthProperties(
        String issuer,
        String audience,
        @Nullable String signingKey,
        @DefaultValue List<String> verifyKeys,
        @Nullable String jwksUrl,
        @DefaultValue("15m") Duration accessTtl,
        @DefaultValue("720h") Duration refreshTtl,
        @DefaultValue("EdDSA") List<String> acceptAlgs,
        @DefaultValue("2") int passwordHashConcurrency) {

    public static final Duration REVOCATION_GRACE = Duration.ofSeconds(60);

    public AuthProperties {
        if (issuer == null || issuer.isBlank() || audience == null || audience.isBlank()) {
            throw new IllegalArgumentException("AUTH_ISSUER and AUTH_AUDIENCE must be set");
        }
        verifyKeys = verifyKeys.stream().filter(k -> !k.isBlank()).toList();
        for (String alg : acceptAlgs) {
            if (!alg.equals("EdDSA") && !alg.equals("Ed25519")) {
                throw new IllegalArgumentException(
                        "AUTH_ACCEPT_ALGS only accepts EdDSA and Ed25519; got \"" + alg + "\"");
            }
        }
        role(signingKey, jwksUrl);
    }

    public AuthRole role() {
        return role(signingKey, jwksUrl);
    }

    /** 吊销键的 TTL：access 有效期加 60 秒。 */
    public Duration revocationTtl() {
        return accessTtl.plus(REVOCATION_GRACE);
    }

    static AuthRole role(@Nullable String signingKey, @Nullable String jwksUrl) {
        boolean signs = signingKey != null && !signingKey.isBlank();
        boolean verifies = jwksUrl != null && !jwksUrl.isBlank();
        if (signs == verifies) {
            throw new IllegalArgumentException("Exactly one of AUTH_SIGNING_KEY and AUTH_JWKS_URL must be set");
        }
        return signs ? AuthRole.ISSUER : AuthRole.VERIFIER;
    }
}
