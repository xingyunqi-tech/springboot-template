package tech.xingyunqi.template.sessions;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * refresh 明文（32 字节随机，base64url）、其 SHA-256，以及宽限期令牌对的 AES-256-GCM 加密：密钥为 HKDF-SHA256(旧 refresh 明文)，密文格式为 12 字节 IV +
 * 密文与标签。
 */
final class RefreshTokens {

    static final int TOKEN_BYTES = 32;
    static final int IV_BYTES = 12;
    static final int TAG_BITS = 128;
    private static final byte[] HKDF_INFO = "refresh-grace-v1".getBytes(StandardCharsets.UTF_8);
    private static final SecureRandom RANDOM = new SecureRandom();

    private RefreshTokens() {}

    static String generate() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static byte[] hash(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static byte[] encrypt(String refreshToken, byte[] plaintext) {
        byte[] iv = new byte[IV_BYTES];
        RANDOM.nextBytes(iv);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(refreshToken), new GCMParameterSpec(TAG_BITS, iv));
            byte[] sealed = cipher.doFinal(plaintext);
            return ByteBuffer.allocate(IV_BYTES + sealed.length)
                    .put(iv)
                    .put(sealed)
                    .array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static byte[] decrypt(String refreshToken, byte[] payload) throws GeneralSecurityException {
        if (payload.length <= IV_BYTES) {
            throw new GeneralSecurityException("payload too short");
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(refreshToken), new GCMParameterSpec(TAG_BITS, payload, 0, IV_BYTES));
        return cipher.doFinal(payload, IV_BYTES, payload.length - IV_BYTES);
    }

    /** RFC 5869 HKDF-SHA256，空盐，输出 32 字节。 */
    static SecretKeySpec key(String refreshToken) throws GeneralSecurityException {
        Mac extract = Mac.getInstance("HmacSHA256");
        extract.init(new SecretKeySpec(new byte[32], "HmacSHA256"));
        byte[] prk = extract.doFinal(refreshToken.getBytes(StandardCharsets.UTF_8));
        Mac expand = Mac.getInstance("HmacSHA256");
        expand.init(new SecretKeySpec(prk, "HmacSHA256"));
        expand.update(HKDF_INFO);
        expand.update((byte) 1);
        return new SecretKeySpec(expand.doFinal(), "AES");
    }
}
