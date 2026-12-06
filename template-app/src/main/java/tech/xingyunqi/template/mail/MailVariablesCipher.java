package tech.xingyunqi.template.mail;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.security.AuthProperties;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** 邮件变量（含一次性令牌链接）以 AES-256-GCM 加密后作为任务参数，密钥由 {@code AUTH_SIGNING_KEY} 派生。 */
@Component
@ConditionalOnText("app.auth.signing-key")
class MailVariablesCipher {

    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final TypeReference<LinkedHashMap<String, String>> VARIABLES = new TypeReference<>() {};

    private final SecretKeySpec key;
    private final JsonMapper json;
    private final SecureRandom random = new SecureRandom();

    MailVariablesCipher(AuthProperties properties, JsonMapper json) {
        this.key = new SecretKeySpec(derive(Objects.requireNonNull(properties.signingKey())), "AES");
        this.json = json;
    }

    String seal(Map<String, String> variables) {
        byte[] iv = new byte[IV_LENGTH];
        random.nextBytes(iv);
        byte[] sealed = cipher(Cipher.ENCRYPT_MODE, iv, json.writeValueAsBytes(variables));
        byte[] out = Arrays.copyOf(iv, IV_LENGTH + sealed.length);
        System.arraycopy(sealed, 0, out, IV_LENGTH, sealed.length);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(out);
    }

    Map<String, String> open(String sealed) {
        byte[] bytes = Base64.getUrlDecoder().decode(sealed);
        byte[] plain = cipher(
                Cipher.DECRYPT_MODE,
                Arrays.copyOf(bytes, IV_LENGTH),
                Arrays.copyOfRange(bytes, IV_LENGTH, bytes.length));
        return json.readValue(plain, VARIABLES);
    }

    private byte[] cipher(int mode, byte[] iv, byte[] input) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, iv));
            return cipher.doFinal(input);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Mail variables cannot be processed", e);
        }
    }

    private static byte[] derive(String secret) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(("mail-job-variables\0" + secret).getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
