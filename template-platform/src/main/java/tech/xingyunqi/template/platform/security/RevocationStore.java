package tech.xingyunqi.template.platform.security;

import java.time.Duration;

/** 约定 §5.1 会话吊销键 {@code auth:revoked:sid:{sid}}。 */
public interface RevocationStore {

    String KEY_PREFIX = "auth:revoked:sid:";

    /** 存储出错时抛 {@link RevocationCheckUnavailableException}。 */
    boolean isRevoked(String sessionId);

    void revoke(String sessionId, Duration ttl);
}
