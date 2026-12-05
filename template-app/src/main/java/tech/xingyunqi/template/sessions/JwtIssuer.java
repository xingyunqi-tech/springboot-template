package tech.xingyunqi.template.sessions;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.platform.Ids;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.security.AuthProperties;
import tech.xingyunqi.template.platform.security.Ed25519Keys;
import tech.xingyunqi.template.platform.security.EdDsa;
import tech.xingyunqi.template.platform.security.Role;

/** 约定 §5.1 access：{@code AUTH_SIGNING_KEY} 签名，头部 {@code alg: EdDSA} 与 {@code kid}。 */
@Component
@ConditionalOnText("app.auth.signing-key")
public class JwtIssuer {

    private final Ed25519Keys.SigningKey key;
    private final AuthProperties properties;
    private final Clock clock;

    public JwtIssuer(Ed25519Keys.SigningKey key, AuthProperties properties, Clock clock) {
        this.key = key;
        this.properties = properties;
        this.clock = clock;
    }

    public String issue(SessionUser user, UUID sessionId, Instant authTime) {
        Instant now = clock.instant();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(properties.issuer())
                .audience(properties.audience())
                .subject(user.id().toString())
                .claim("sid", sessionId.toString())
                .claim("roles", user.roles().stream().sorted().map(Role::code).toList())
                .claim("email_verified", user.emailVerified())
                .claim("auth_time", authTime.getEpochSecond())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(properties.accessTtl())))
                .jwtID(Ids.uuidV7().toString())
                .build();
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.EdDSA)
                        .type(JOSEObjectType.JWT)
                        .keyID(key.kid())
                        .build(),
                claims);
        try {
            jwt.sign(new EdDsa.Signer(Objects.requireNonNull(key.privateKey())));
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
        return jwt.serialize();
    }

    public long expiresIn() {
        return properties.accessTtl().toSeconds();
    }
}
