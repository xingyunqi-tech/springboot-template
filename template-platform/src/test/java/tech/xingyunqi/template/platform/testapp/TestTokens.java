package tech.xingyunqi.template.platform.testapp;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import tech.xingyunqi.template.platform.security.Ed25519Keys;
import tech.xingyunqi.template.platform.security.EdDsa;

public final class TestTokens {

    public static final String ISSUER = "https://issuer.test";
    public static final String AUDIENCE = "platform-test";
    public static final KeyPair KEYS = generate();
    private static final String PEM_TYPE = "PRIVATE KEY";
    public static final String PRIVATE_PEM = "-----BEGIN " + PEM_TYPE + "-----\n"
            + Base64.getMimeEncoder().encodeToString(KEYS.getPrivate().getEncoded())
            + "\n-----END " + PEM_TYPE + "-----\n";

    private TestTokens() {}

    public static String access(UUID userId, List<String> roles, Instant expiresAt) {
        return access(userId, roles, expiresAt, Instant.now(), true);
    }

    public static String access(
            UUID userId, List<String> roles, Instant expiresAt, Instant authTime, boolean emailVerified) {
        byte[] publicKey = Ed25519Keys.raw(KEYS.getPublic());
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .audience(AUDIENCE)
                .subject(userId.toString())
                .claim("sid", UUID.randomUUID().toString())
                .claim("roles", roles)
                .claim("email_verified", emailVerified)
                .claim("auth_time", authTime.getEpochSecond())
                .issueTime(Date.from(expiresAt.minus(15, ChronoUnit.MINUTES)))
                .expirationTime(Date.from(expiresAt))
                .build();
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.EdDSA)
                        .keyID(Ed25519Keys.kid(publicKey))
                        .build(),
                claims);
        try {
            jwt.sign(new EdDsa.Signer(KEYS.getPrivate()));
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
