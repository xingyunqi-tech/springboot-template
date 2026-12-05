package tech.xingyunqi.template.platform.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/** 约定 §5.1 的 access 校验：{@code exp}（偏差 30 秒，过期为 {@code token_expired}）、{@code nbf}、{@code iss}、{@code aud}。 */
public final class TokenValidators {

    public static final String TOKEN_EXPIRED = "token_expired";
    public static final Duration CLOCK_SKEW = Duration.ofSeconds(30);

    private TokenValidators() {}

    public static OAuth2TokenValidator<Jwt> expiry(Clock clock) {
        return jwt -> {
            Instant now = clock.instant();
            Instant expiresAt = jwt.getExpiresAt();
            if (expiresAt == null) {
                return invalid("exp is required");
            }
            if (now.isAfter(expiresAt.plus(CLOCK_SKEW))) {
                return OAuth2TokenValidatorResult.failure(new OAuth2Error(TOKEN_EXPIRED, "Token expired", null));
            }
            Instant notBefore = jwt.getNotBefore();
            if (notBefore != null && now.isBefore(notBefore.minus(CLOCK_SKEW))) {
                return invalid("Token is not yet valid");
            }
            return OAuth2TokenValidatorResult.success();
        };
    }

    public static OAuth2TokenValidator<Jwt> issuer(String issuer) {
        return jwt -> issuer.equals(jwt.getClaimAsString("iss"))
                ? OAuth2TokenValidatorResult.success()
                : invalid("Unexpected issuer");
    }

    public static OAuth2TokenValidator<Jwt> audience(String audience) {
        return jwt -> {
            List<String> values = jwt.getAudience();
            return values != null && values.contains(audience)
                    ? OAuth2TokenValidatorResult.success()
                    : invalid("Unexpected audience");
        };
    }

    public static OAuth2TokenValidator<Jwt> claims() {
        return jwt -> jwt.getSubject() == null || jwt.getClaimAsString("sid") == null
                ? invalid("sub and sid are required")
                : OAuth2TokenValidatorResult.success();
    }

    static OAuth2TokenValidatorResult invalid(String description) {
        return OAuth2TokenValidatorResult.failure(new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, description, null));
    }
}
