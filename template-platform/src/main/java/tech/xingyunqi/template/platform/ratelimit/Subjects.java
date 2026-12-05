package tech.xingyunqi.template.platform.ratelimit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/** 约定 §7 限流主体。 */
public final class Subjects {

    private Subjects() {}

    public static String user(UUID userId) {
        return "u:" + userId;
    }

    public static String session(String sessionId) {
        return "s:" + sessionId;
    }

    /** {@code normalized} 为按约定 §4 规范化后的邮箱或手机号。 */
    public static String account(String normalized) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(normalized.getBytes(StandardCharsets.UTF_8));
            return "a:" + HexFormat.of().formatHex(digest).substring(0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
