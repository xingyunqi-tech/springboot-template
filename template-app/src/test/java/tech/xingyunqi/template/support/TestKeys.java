package tech.xingyunqi.template.support;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;

/** 测试运行时生成的 Ed25519 签名密钥。 */
public final class TestKeys {

    public static final String ISSUER = "https://auth.test";
    public static final String AUDIENCE = "template-test";
    public static final KeyPair KEYS = generate();
    private static final String PEM_TYPE = "PRIVATE KEY";
    public static final String PRIVATE_PEM = "-----BEGIN " + PEM_TYPE + "-----\n"
            + Base64.getMimeEncoder().encodeToString(KEYS.getPrivate().getEncoded())
            + "\n-----END " + PEM_TYPE + "-----\n";

    private TestKeys() {}

    private static KeyPair generate() {
        try {
            return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
