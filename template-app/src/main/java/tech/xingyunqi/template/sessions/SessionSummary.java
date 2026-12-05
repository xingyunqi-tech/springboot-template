package tech.xingyunqi.template.sessions;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record SessionSummary(
        UUID id, @Nullable String userAgent, @Nullable String ip, Instant createdAt, Instant lastActiveAt) {}
