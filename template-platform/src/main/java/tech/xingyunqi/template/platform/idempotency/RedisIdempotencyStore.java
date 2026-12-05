package tech.xingyunqi.template.platform.idempotency;

import java.time.Duration;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.json.JsonMapper;

/** 记录以 JSON 字符串保存。 */
public final class RedisIdempotencyStore implements IdempotencyStore {

    private final StringRedisTemplate redis;
    private final JsonMapper json;

    public RedisIdempotencyStore(StringRedisTemplate redis, JsonMapper json) {
        this.redis = redis;
        this.json = json;
    }

    @Override
    public Optional<IdempotencyRecord> get(String key) {
        String value = redis.opsForValue().get(key);
        return value == null ? Optional.empty() : Optional.of(json.readValue(value, IdempotencyRecord.class));
    }

    @Override
    public boolean begin(String key, IdempotencyRecord pending, Duration ttl) {
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, json.writeValueAsString(pending), ttl));
    }

    @Override
    public void complete(String key, IdempotencyRecord done, Duration ttl) {
        redis.opsForValue().set(key, json.writeValueAsString(done), ttl);
    }

    @Override
    public void release(String key) {
        redis.delete(key);
    }
}
