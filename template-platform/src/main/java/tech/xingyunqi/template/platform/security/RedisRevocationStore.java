package tech.xingyunqi.template.platform.security;

import java.time.Duration;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Redis 实现；值为 {@code 1}。 */
public final class RedisRevocationStore implements RevocationStore {

    private final StringRedisTemplate redis;

    public RedisRevocationStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public boolean isRevoked(String sessionId) {
        try {
            return Boolean.TRUE.equals(redis.hasKey(KEY_PREFIX + sessionId));
        } catch (DataAccessException e) {
            throw new RevocationCheckUnavailableException(e);
        }
    }

    @Override
    public void revoke(String sessionId, Duration ttl) {
        redis.opsForValue().set(KEY_PREFIX + sessionId, "1", ttl);
    }
}
