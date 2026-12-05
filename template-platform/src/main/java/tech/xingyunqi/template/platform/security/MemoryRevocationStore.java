package tech.xingyunqi.template.platform.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 未配置 {@code REDIS_URL} 时的进程内实现。 */
public final class MemoryRevocationStore implements RevocationStore {

    private final Clock clock;
    private final Map<String, Instant> revoked = new ConcurrentHashMap<>();

    public MemoryRevocationStore(Clock clock) {
        this.clock = clock;
    }

    @Override
    public boolean isRevoked(String sessionId) {
        Instant expiresAt = revoked.get(sessionId);
        if (expiresAt == null) {
            return false;
        }
        if (clock.instant().isBefore(expiresAt)) {
            return true;
        }
        revoked.remove(sessionId, expiresAt);
        return false;
    }

    @Override
    public void revoke(String sessionId, Duration ttl) {
        Instant now = clock.instant();
        revoked.values().removeIf(expiresAt -> !now.isBefore(expiresAt));
        revoked.put(sessionId, now.plus(ttl));
    }
}
