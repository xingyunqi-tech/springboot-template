package tech.xingyunqi.template.audit.persistence;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;
import tech.xingyunqi.template.jdbc.Json;

@Table("audit_logs")
public record AuditLogEntity(
        @Id @Nullable UUID id,
        @Nullable UUID actorId,
        String action,
        String resourceType,
        @Nullable String resourceId,
        @Nullable String requestId,
        @Nullable String ip,
        Json metadata,
        @CreatedDate @Nullable Instant createdAt) {}
