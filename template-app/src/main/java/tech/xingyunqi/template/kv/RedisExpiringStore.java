package tech.xingyunqi.template.kv;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;

/** Redis 不可用时 503 {@code common.serviceUnavailable}（约定 §2.4）。 */
final class RedisExpiringStore implements ExpiringStore {

    private static final RedisScript<Long> INCREMENT = RedisScript.of(
            "local v = redis.call('INCR', KEYS[1]) if v == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end return v",
            Long.class);

    private final StringRedisTemplate redis;

    RedisExpiringStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public Optional<String> get(String key) {
        return call(() -> Optional.ofNullable(redis.opsForValue().get(key)));
    }

    @Override
    public void set(String key, String value, Duration ttl) {
        call(() -> {
            redis.opsForValue().set(key, value, ttl);
            return null;
        });
    }

    @Override
    public boolean setIfAbsent(String key, String value, Duration ttl) {
        return call(() -> Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, value, ttl)));
    }

    @Override
    public long increment(String key, Duration ttl) {
        Long value = call(() -> redis.execute(INCREMENT, List.of(key), Long.toString(ttl.toMillis())));
        return value == null ? 0 : value;
    }

    @Override
    public Duration ttl(String key) {
        Long millis = call(() -> redis.getExpire(key, TimeUnit.MILLISECONDS));
        return millis == null || millis < 0 ? Duration.ZERO : Duration.ofMillis(millis);
    }

    @Override
    public boolean delete(String key) {
        return call(() -> Boolean.TRUE.equals(redis.delete(key)));
    }

    private static <T> T call(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (DataAccessException e) {
            throw AppException.retryAfter(ErrorCode.SERVICE_UNAVAILABLE, 1);
        }
    }
}
