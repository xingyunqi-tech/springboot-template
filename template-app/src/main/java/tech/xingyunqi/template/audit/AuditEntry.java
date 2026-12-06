package tech.xingyunqi.template.audit;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** 一条审计日志。 */
public record AuditEntry(
        UUID id,
        @Nullable UUID actorId,
        String action,
        String resourceType,
        @Nullable String resourceId,
        @Nullable String requestId,
        @Nullable String ip,
        Instant createdAt) {}
