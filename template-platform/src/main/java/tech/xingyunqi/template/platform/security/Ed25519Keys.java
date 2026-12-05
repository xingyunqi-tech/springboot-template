package tech.xingyunqi.template.platform.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.interfaces.EdECPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters;

/** Ed25519 PEM 解析、原始公钥与约定 §5.1 的 JWK（RFC 7638 指纹作 {@code kid}）。 */
public final class Ed25519Keys {

    public static final String ALGORITHM = "Ed25519";

    private static final byte[] X509_PREFIX = {0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x70, 0x03, 0x21, 0x00};
    private static final int KEY_LENGTH = 32;

    /** 签名私钥及其原始公钥与 {@code kid}。 */
    public record SigningKey(PrivateKey privateKey, byte[] publicKey, String kid) {}

    private Ed25519Keys() {}

    public static SigningKey signingKey(String pem) {
        PrivateKey key = parsePrivate(pem);
        byte[] publicKey = publicOf(key);
        return new SigningKey(key, publicKey, kid(publicKey));
    }

    public static PrivateKey parsePrivate(String pem) {
        try {
            return KeyFactory.getInstance(ALGORITHM).generatePrivate(new PKCS8EncodedKeySpec(der(pem, "PRIVATE KEY")));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalArgumentException("AUTH_SIGNING_KEY is not an Ed25519 PKCS#8 PEM private key", e);
        }
    }

    /** X.509 PEM 公钥的原始 32 字节。 */
    public static byte[] parsePublic(String pem) {
        try {
            PublicKey key =
                    KeyFactory.getInstance(ALGORITHM).generatePublic(new X509EncodedKeySpec(der(pem, "PUBLIC KEY")));
            return raw(key);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "AUTH_VERIFY_KEYS contains a value that is not an Ed25519 PEM public key", e);
        }
    }

    public static byte[] publicOf(PrivateKey key) {
        if (!(key instanceof EdECPrivateKey edec)) {
            throw new IllegalArgumentException("Not an Ed25519 private key");
        }
        byte[] seed =
                edec.getBytes().orElseThrow(() -> new IllegalArgumentException("Ed25519 private key has no seed"));
        return new Ed25519PrivateKeyParameters(seed, 0).generatePublicKey().getEncoded();
    }

    public static byte[] raw(PublicKey key) {
        byte[] encoded = key.getEncoded();
        return Arrays.copyOfRange(encoded, encoded.length - KEY_LENGTH, encoded.length);
    }

    public static PublicKey toPublicKey(byte[] raw) {
        if (raw.length != KEY_LENGTH) {
            throw new IllegalArgumentException("Ed25519 public key must be 32 bytes");
        }
        byte[] encoded = Arrays.copyOf(X509_PREFIX, X509_PREFIX.length + KEY_LENGTH);
        System.arraycopy(raw, 0, encoded, X509_PREFIX.length, KEY_LENGTH);
        try {
            return KeyFactory.getInstance(ALGORITHM).generatePublic(new X509EncodedKeySpec(encoded));
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("Invalid Ed25519 public key", e);
        }
    }

    public static String kid(byte[] publicKey) {
        String members = "{\"crv\":\"Ed25519\",\"kty\":\"OKP\",\"x\":\"" + base64Url(publicKey) + "\"}";
        try {
            return base64Url(MessageDigest.getInstance("SHA-256").digest(members.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** JWKS 中的一项：{@code kty}、{@code crv}、{@code x}、{@code kid}、{@code alg}、{@code use}。 */
    public static Map<String, String> jwk(byte[] publicKey) {
        Map<String, String> jwk = new LinkedHashMap<>();
        jwk.put("kty", "OKP");
        jwk.put("crv", "Ed25519");
        jwk.put("x", base64Url(publicKey));
        jwk.put("kid", kid(publicKey));
        jwk.put("alg", "EdDSA");
        jwk.put("use", "sig");
        return jwk;
    }

    static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] der(String pem, String type) {
        String body = pem.replace("\\n", "\n")
                .replace("-----BEGIN " + type + "-----", "")
                .replace("-----END " + type + "-----", "")
                .replaceAll("\\s", "");
        return Base64.getDecoder().decode(body);
    }
}
