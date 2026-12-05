package tech.xingyunqi.template.platform.ratelimit;

import java.time.Clock;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** 未配置 {@code REDIS_URL} 时的进程内实现，最多保留 {@value #MAX_KEYS} 个键。 */
public final class MemoryRateLimitStore implements RateLimitStore {

    static final int MAX_KEYS = 10_000;

    private final Clock clock;
    private final Map<String, Long> tats = new LinkedHashMap<>();

    public MemoryRateLimitStore(Clock clock) {
        this.clock = clock;
    }

    @Override
    public synchronized Decision consume(String key, long interval, int burst) {
        long now = clock.millis();
        Gcra.Outcome outcome = Gcra.consume(current(key, now), now, interval, burst);
        Long tat = outcome.tat();
        if (tat != null) {
            if (!tats.containsKey(key) && tats.size() >= MAX_KEYS) {
                evict(now);
            }
            tats.put(key, tat);
        }
        return outcome.decision();
    }

    @Override
    public synchronized Decision peek(String key, long interval, int burst) {
        long now = clock.millis();
        return Gcra.peek(current(key, now), now, interval, burst);
    }

    @Override
    public synchronized void reset(String key) {
        tats.remove(key);
    }

    synchronized int size() {
        return tats.size();
    }

    private @Nullable Long current(String key, long now) {
        Long tat = tats.get(key);
        if (tat != null && tat <= now) {
            tats.remove(key);
            return null;
        }
        return tat;
    }

    private void evict(long now) {
        tats.values().removeIf(tat -> tat <= now);
        Iterator<String> oldest = tats.keySet().iterator();
        while (tats.size() >= MAX_KEYS && oldest.hasNext()) {
            oldest.next();
            oldest.remove();
        }
    }
}
