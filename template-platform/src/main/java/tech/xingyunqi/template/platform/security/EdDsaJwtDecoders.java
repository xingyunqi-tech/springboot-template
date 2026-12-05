package tech.xingyunqi.template.platform.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;
import java.time.Clock;
import java.util.Set;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/** 约定 §5.1 的 access 解码器：EdDSA 验签 + {@link TokenValidators} + 吊销检查。 */
public final class EdDsaJwtDecoders {

    private EdDsaJwtDecoders() {}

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
        return decoder;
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
