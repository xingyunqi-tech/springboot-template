package tech.xingyunqi.template.platform.redis;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

/** 互斥锁：Redis {@code {service}:lock:{key}}，{@code SET NX PX} 占用、Lua 比较 token 后删除；未配置 Redis 时为进程内锁。 */
public final class LockService {

    static final RedisScript<Long> RELEASE = RedisScript.of(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private record Held(String token, Instant expiresAt) {}

    private final @Nullable StringRedisTemplate redis;
    private final RedisKeys keys;
    private final Clock clock;
    private final Map<String, Held> local = new ConcurrentHashMap<>();

    public LockService(@Nullable StringRedisTemplate redis, RedisKeys keys, Clock clock) {
        this.redis = redis;
        this.keys = keys;
        this.clock = clock;
    }

    /** 成功时返回释放用的 token。 */
    public Optional<String> tryAcquire(String key, Duration ttl) {
        String token = UUID.randomUUID().toString();
        String redisKey = keys.key("lock:" + key);
        if (redis != null) {
            Boolean acquired = redis.opsForValue().setIfAbsent(redisKey, token, ttl);
            return Boolean.TRUE.equals(acquired) ? Optional.of(token) : Optional.empty();
        }
        Instant now = clock.instant();
        Held candidate = new Held(token, now.plus(ttl));
        Held held = local.compute(
                redisKey,
                (ignored, current) -> current == null || !now.isBefore(current.expiresAt()) ? candidate : current);
        return held == candidate ? Optional.of(token) : Optional.empty();
    }

    public void release(String key, String token) {
        String redisKey = keys.key("lock:" + key);
        if (redis != null) {
            redis.execute(RELEASE, List.of(redisKey), token);
            return;
        }
        local.computeIfPresent(redisKey, (ignored, held) -> held.token().equals(token) ? null : held);
    }
}
