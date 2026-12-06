package tech.xingyunqi.template.platform.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.KeySourceException;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import java.time.Clock;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * 约定 §5.1 的 access 解码器：EdDSA 验签 + {@link TokenValidators} + 吊销检查；取不到 JWK 集时抛 {@link KeySetUnavailableException}，其余失败都是
 * {@link BadJwtException}。
 */
public final class EdDsaJwtDecoders {

    private static final Logger LOG = LoggerFactory.getLogger(EdDsaJwtDecoders.class);

    private EdDsaJwtDecoders() {}

    private static Throwable rootCause(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }

    public static JwtDecoder create(
            JWKSource<SecurityContext> source,
            Set<JWSAlgorithm> accepted,
            AuthProperties properties,
            RevocationStore revocations,
            Clock clock) {
        DefaultJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
        processor.setJWSKeySelector(new Ed25519KeySelector(source, accepted));
        processor.setJWSVerifierFactory(new EdDsa.VerifierFactory(accepted));
        processor.setJWTClaimsSetVerifier((claims, context) -> {});
        NimbusJwtDecoder decoder = new NimbusJwtDecoder(processor);
        OAuth2TokenValidator<Jwt> token = new DelegatingOAuth2TokenValidator<>(
                TokenValidators.expiry(clock),
                TokenValidators.issuer(properties.issuer()),
                TokenValidators.audience(properties.audience()),
                TokenValidators.claims());
        OAuth2TokenValidator<Jwt> revoked = revocation(revocations);
        decoder.setJwtValidator(jwt -> {
            OAuth2TokenValidatorResult result = token.validate(jwt);
            return result.hasErrors() ? result : revoked.validate(jwt);
        });
        return value -> {
            try {
                return decoder.decode(value);
            } catch (BadJwtException e) {
                throw e;
            } catch (JwtException e) {
                if (SecurityErrorHandlers.causedBy(e, KeySourceException.class)) {
                    LOG.warn("JWK set unavailable: {}", rootCause(e).toString());
                    throw new KeySetUnavailableException(e);
                }
                throw new BadJwtException("Invalid token", e);
            }
        };
    }

    static OAuth2TokenValidator<Jwt> revocation(RevocationStore revocations) {
        return jwt -> {
            String sid = jwt.getClaimAsString("sid");
            return sid != null && revocations.isRevoked(sid)
                    ? TokenValidators.invalid("Session revoked")
                    : OAuth2TokenValidatorResult.success();
        };
    }
}
