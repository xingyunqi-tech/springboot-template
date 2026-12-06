package tech.xingyunqi.template.audit.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tech.xingyunqi.template.audit.AuditEntry;
import tech.xingyunqi.template.audit.AuditService;
import tech.xingyunqi.template.platform.error.ValidationException;
import tech.xingyunqi.template.platform.web.CursorQuery;
import tech.xingyunqi.template.platform.web.CursorResponse;
import tech.xingyunqi.template.platform.web.Cursors;

/** 审计日志查询（{@code audit:read}）。 */
@RestController
@RequestMapping("/audit-logs")
@Tag(name = "audit")
public class AuditLogController {

    /** 一条审计日志。 */
    public record AuditLogResponse(
            UUID id,
            @Nullable UUID actorId,
            String action,
            String resourceType,
            @Nullable String resourceId,
            @Nullable String requestId,
            @Nullable String ip,
            Instant createdAt) {

        static AuditLogResponse of(AuditEntry entry) {
            return new AuditLogResponse(
                    entry.id(),
                    entry.actorId(),
                    entry.action(),
                    entry.resourceType(),
                    entry.resourceId(),
                    entry.requestId(),
                    entry.ip(),
                    entry.createdAt());
        }
    }

    private final AuditService audit;

    public AuditLogController(AuditService audit) {
        this.audit = audit;
    }

    @PreAuthorize("hasAuthority('audit:read')")
    @Operation(operationId = "listAuditLogs")
    @GetMapping
    public CursorResponse<AuditLogResponse> listAuditLogs(
            @Valid CursorQuery query,
            @RequestParam(required = false) @Nullable UUID actorId,
            @RequestParam(required = false) @Nullable String action,
            @RequestParam(required = false) @Nullable String resourceType) {
        int limit = query.limitOrDefault();
        List<AuditEntry> page = audit.list(after(query.position()), actorId, action, resourceType, limit + 1);
        List<AuditLogResponse> items =
                page.stream().limit(limit).map(AuditLogResponse::of).toList();
        String next = null;
        if (page.size() > limit) {
            AuditLogResponse last = items.getLast();
            next = Cursors.encode(last.createdAt().toString(), last.id());
        }
        return new CursorResponse<>(items, next);
    }

    private static AuditService.@Nullable Position after(Cursors.@Nullable Position position) {
        if (position == null) {
            return null;
        }
        try {
            return new AuditService.Position(Instant.parse(position.key()), position.id());
        } catch (DateTimeParseException e) {
            throw ValidationException.of("query.cursor", "format");
        }
    }
}
