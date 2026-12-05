package tech.xingyunqi.template.platform.idempotency;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** 未配置 {@code REDIS_URL} 时的进程内实现。 */
public final class MemoryIdempotencyStore implements IdempotencyStore {

    private record Entry(IdempotencyRecord record, Instant expiresAt) {}

    private final Clock clock;
    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    public MemoryIdempotencyStore(Clock clock) {
        this.clock = clock;
    }

    @Override
    public Optional<IdempotencyRecord> get(String key) {
        Entry entry = entries.get(key);
        if (entry == null || !clock.instant().isBefore(entry.expiresAt())) {
            return Optional.empty();
        }
        return Optional.of(entry.record());
    }

    @Override
    public boolean begin(String key, IdempotencyRecord pending, Duration ttl) {
        Instant now = clock.instant();
        entries.values().removeIf(entry -> !now.isBefore(entry.expiresAt()));
        return entries.putIfAbsent(key, new Entry(pending, now.plus(ttl))) == null;
    }

    @Override
    public void complete(String key, IdempotencyRecord done, Duration ttl) {
        entries.put(key, new Entry(done, clock.instant().plus(ttl)));
    }

    @Override
    public void release(String key) {
        entries.remove(key);
    }
}
