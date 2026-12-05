package tech.xingyunqi.template.platform.redis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import tech.xingyunqi.template.platform.idempotency.IdempotencyRecord;
import tech.xingyunqi.template.platform.idempotency.RedisIdempotencyStore;
import tech.xingyunqi.template.platform.ratelimit.Decision;
import tech.xingyunqi.template.platform.ratelimit.RedisRateLimitStore;
import tech.xingyunqi.template.platform.security.RedisRevocationStore;
import tech.xingyunqi.template.platform.security.RevocationCheckUnavailableException;
import tech.xingyunqi.template.platform.security.RevocationStore;
import tech.xingyunqi.template.platform.testapp.TestContainers;
import tools.jackson.databind.json.JsonMapper;

class RedisStoresIT {

    private static StringRedisTemplate redis;

    @BeforeAll
    static void connect() {
        redis = TestContainers.redisTemplate(TestContainers.redisUrl());
    }

    @AfterAll
    static void disconnect() {
        TestContainers.close(redis);
    }

    private static String unique(String prefix) {
        return prefix + UUID.randomUUID();
    }

    @Test
    void storesGcraTatAsMillisecondsWithMatchingExpiry() {
        RedisRateLimitStore store = new RedisRateLimitStore(redis);
        String key = unique("rl:test:");
        Decision first = store.consume(key, 1_000, 2);
        assertThat(first.allowed()).isTrue();
        assertThat(first.remaining()).isEqualTo(1);
        String tat = redis.opsForValue().get(key);
        assertThat(tat).matches("\\d+");
        long serverNow = redis.execute(
                (RedisCallback<Long>) connection -> connection.serverCommands().time());
        Long pttl = redis.getExpire(key, TimeUnit.MILLISECONDS);
        assertThat(pttl).isBetween(800L, 1_000L);
        assertThat(Long.parseLong(tat) - serverNow).isBetween(pttl - 50, pttl + 50);
        assertThat(store.consume(key, 1_000, 2).remaining()).isZero();
        Decision rejected = store.consume(key, 1_000, 2);
        assertThat(rejected.allowed()).isFalse();
        assertThat(rejected.retryAfterMillis()).isPositive();
        assertThat(store.peek(key, 1_000, 2).allowed()).isFalse();
        store.reset(key);
        assertThat(store.peek(key, 1_000, 2).remaining()).isEqualTo(2);
    }

    @Test
    void beginsCompletesAndReleasesIdempotencyRecords() {
        RedisIdempotencyStore store =
                new RedisIdempotencyStore(redis, JsonMapper.builder().build());
        String key = unique("svc:idem:");
        assertThat(store.begin(key, IdempotencyRecord.pending("h"), Duration.ofMinutes(5)))
                .isTrue();
        assertThat(store.begin(key, IdempotencyRecord.pending("h"), Duration.ofMinutes(5)))
                .isFalse();
        assertThat(store.get(key))
                .hasValueSatisfying(record -> assertThat(record.isPending()).isTrue());
        IdempotencyRecord done = new IdempotencyRecord(IdempotencyRecord.DONE, "h", 201, "application/json", "e30=");
        store.complete(key, done, Duration.ofHours(24));
        assertThat(store.get(key)).contains(done);
        assertThat(redis.getExpire(key, TimeUnit.HOURS)).isBetween(23L, 24L);
        store.release(key);
        assertThat(store.get(key)).isEmpty();
    }

    @Test
    void writesRevocationKeysWithTtl() {
        RedisRevocationStore store = new RedisRevocationStore(redis);
        String sid = UUID.randomUUID().toString();
        assertThat(store.isRevoked(sid)).isFalse();
        store.revoke(sid, Duration.ofMinutes(16));
        assertThat(store.isRevoked(sid)).isTrue();
        assertThat(redis.hasKey(RevocationStore.KEY_PREFIX + sid)).isTrue();
        assertThat(redis.getExpire(RevocationStore.KEY_PREFIX + sid, TimeUnit.SECONDS))
                .isBetween(950L, 960L);
    }

    @Test
    void reportsRevocationCheckUnavailableWhenRedisIsDown() {
        StringRedisTemplate unreachable = TestContainers.redisTemplate("redis://127.0.0.1:1");
        try {
            RedisRevocationStore store = new RedisRevocationStore(unreachable);
            assertThatThrownBy(() -> store.isRevoked("sid")).isInstanceOf(RevocationCheckUnavailableException.class);
        } finally {
            TestContainers.close(unreachable);
        }
    }

    @Test
    void locksAreExclusiveAndReleasedOnlyByOwner() {
        LockService locks = new LockService(redis, new RedisKeys("svc"), Clock.systemUTC());
        String name = UUID.randomUUID().toString();
        String token = locks.tryAcquire(name, Duration.ofSeconds(30)).orElseThrow();
        assertThat(redis.opsForValue().get("svc:lock:" + name)).isEqualTo(token);
        assertThat(locks.tryAcquire(name, Duration.ofSeconds(30))).isEmpty();
        locks.release(name, "someone-else");
        assertThat(locks.tryAcquire(name, Duration.ofSeconds(30))).isEmpty();
        locks.release(name, token);
        assertThat(locks.tryAcquire(name, Duration.ofSeconds(30))).isPresent();
    }

    @Test
    void fallsBackToInProcessLocksWithoutRedis() {
        LockService locks = new LockService(null, new RedisKeys("svc"), Clock.systemUTC());
        String token = locks.tryAcquire("job", Duration.ofSeconds(30)).orElseThrow();
        assertThat(locks.tryAcquire("job", Duration.ofSeconds(30))).isEmpty();
        locks.release("job", token);
        assertThat(locks.tryAcquire("job", Duration.ofSeconds(30))).isPresent();
    }
}
