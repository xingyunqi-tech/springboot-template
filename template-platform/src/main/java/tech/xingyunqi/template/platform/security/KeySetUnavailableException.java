package tech.xingyunqi.template.platform.security;

import org.springframework.security.oauth2.jwt.BadJwtException;

/** 验证角色取不到 {@code AUTH_JWKS_URL} 的 JWK 集；入口点输出 503 {@code common.serviceUnavailable}。 */
public final class KeySetUnavailableException extends BadJwtException {

    private static final long serialVersionUID = 1L;

    public KeySetUnavailableException(Throwable cause) {
        super("JWK set unavailable", cause);
    }
}
