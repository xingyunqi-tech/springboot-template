package tech.xingyunqi.template.platform.security;

import org.springframework.security.oauth2.jwt.BadJwtException;

/** 吊销检查时 Redis 不可用；入口点输出 503 {@code common.serviceUnavailable}。 */
public final class RevocationCheckUnavailableException extends BadJwtException {

    private static final long serialVersionUID = 1L;

    public RevocationCheckUnavailableException(Throwable cause) {
        super("Revocation check unavailable", cause);
    }
}
