package tech.xingyunqi.template.audit;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import tech.xingyunqi.template.audit.persistence.AuditLogEntity;
import tech.xingyunqi.template.audit.persistence.AuditLogQueries;
import tech.xingyunqi.template.audit.persistence.AuditLogRepository;
import tech.xingyunqi.template.jdbc.Json;

@Service
public class AuditService {

    /** 游标位置。 */
    public record Position(Instant createdAt, UUID id) {}

    private final AuditLogRepository logs;
    private final AuditLogQueries queries;

    public AuditService(AuditLogRepository logs, AuditLogQueries queries) {
        this.logs = logs;
        this.queries = queries;
    }

    public void record(
            @Nullable UUID actorId,
            String action,
            String resourceType,
            @Nullable String resourceId,
            @Nullable String requestId,
            @Nullable String ip) {
        logs.save(new AuditLogEntity(
                null, actorId, action, resourceType, resourceId, requestId, ip, Json.EMPTY_OBJECT, null));
    }

    /** 按 {@code (createdAt, id)} 倒序，取严格早于 {@code after} 的至多 {@code limit} 条；可按操作者、动作、资源类型筛选。 */
    public List<AuditEntry> list(
            @Nullable Position after,
            @Nullable UUID actorId,
            @Nullable String action,
            @Nullable String resourceType,
            int limit) {
        return queries
                .page(
                        after == null ? null : after.createdAt(),
                        after == null ? null : after.id(),
                        actorId,
                        action,
                        resourceType,
                        limit)
                .stream()
                .map(AuditService::entry)
                .toList();
    }

    private static AuditEntry entry(AuditLogEntity log) {
        return new AuditEntry(
                Objects.requireNonNull(log.id()),
                log.actorId(),
                log.action(),
                log.resourceType(),
                log.resourceId(),
                log.requestId(),
                log.ip(),
                Objects.requireNonNull(log.createdAt()));
    }
}
