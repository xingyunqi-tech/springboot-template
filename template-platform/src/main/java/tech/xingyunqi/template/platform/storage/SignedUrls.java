package tech.xingyunqi.template.platform.storage;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** 约定 §11.5 {@code getFileContent} 的 {@code expires} / {@code signature}（HMAC-SHA256，{@code FILES_URL_SECRET}）。 */
public final class SignedUrls {

    public record Signature(long expires, String signature) {}

    private final byte[] secret;
    private final Clock clock;

    public SignedUrls(String secret, Clock clock) {
        if (secret.length() < 32) {
            throw new IllegalArgumentException("FILES_URL_SECRET must be at least 32 characters");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.clock = clock;
    }

    public Signature sign(String id, Duration ttl) {
        long expires = clock.instant().plus(ttl).getEpochSecond();
        return new Signature(expires, mac(id, expires));
    }

    public boolean verify(String id, long expires, String signature) {
        if (expires < clock.instant().getEpochSecond()) {
            return false;
        }
        return MessageDigest.isEqual(
                mac(id, expires).getBytes(StandardCharsets.US_ASCII), signature.getBytes(StandardCharsets.US_ASCII));
    }

    private String mac(String id, long expires) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            byte[] digest = mac.doFinal((id + "\n" + expires).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
