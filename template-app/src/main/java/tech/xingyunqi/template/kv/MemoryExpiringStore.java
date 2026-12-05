package tech.xingyunqi.template.kv;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

final class MemoryExpiringStore implements ExpiringStore {

    private record Entry(String value, Instant expiresAt) {}

    private final Map<String, Entry> entries = new HashMap<>();
    private final Clock clock;

    MemoryExpiringStore(Clock clock) {
        this.clock = clock;
    }

    @Override
    public synchronized Optional<String> get(String key) {
        return live(key).map(Entry::value);
    }

    @Override
    public synchronized void set(String key, String value, Duration ttl) {
        Instant now = clock.instant();
        entries.values().removeIf(entry -> !entry.expiresAt().isAfter(now));
        entries.put(key, new Entry(value, clock.instant().plus(ttl)));
    }

    @Override
    public synchronized boolean setIfAbsent(String key, String value, Duration ttl) {
        if (live(key).isPresent()) {
            return false;
        }
        set(key, value, ttl);
        return true;
    }

    @Override
    public synchronized long increment(String key, Duration ttl) {
        Optional<Entry> current = live(key);
        long value = current.map(entry -> Long.parseLong(entry.value())).orElse(0L) + 1;
        Instant expiresAt = current.map(Entry::expiresAt).orElse(clock.instant().plus(ttl));
        entries.put(key, new Entry(Long.toString(value), expiresAt));
        return value;
    }

    @Override
    public synchronized Duration ttl(String key) {
        return live(key)
                .map(entry -> Duration.between(clock.instant(), entry.expiresAt()))
                .orElse(Duration.ZERO);
    }

    @Override
    public synchronized boolean delete(String key) {
        boolean present = live(key).isPresent();
        entries.remove(key);
        return present;
    }

    private Optional<Entry> live(String key) {
        Entry entry = entries.get(key);
        if (entry == null) {
            return Optional.empty();
        }
        if (!entry.expiresAt().isAfter(clock.instant())) {
            entries.remove(key);
            return Optional.empty();
        }
        return Optional.of(entry);
    }
}
