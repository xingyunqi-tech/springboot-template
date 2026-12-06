package tech.xingyunqi.template.audit.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.jdbc.Json;

@Component
public class AuditLogQueries {

    private final JdbcClient jdbc;

    public AuditLogQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** {@code (created_at, id)} 严格小于游标位置的记录，按创建时间倒序。 */
    public List<AuditLogEntity> page(
            @Nullable Instant before,
            @Nullable UUID beforeId,
            @Nullable UUID actorId,
            @Nullable String action,
            @Nullable String resourceType,
            int limit) {
        StringBuilder sql = new StringBuilder("SELECT * FROM audit_logs WHERE true");
        List<Object> params = new ArrayList<>();
        if (before != null && beforeId != null) {
            sql.append(" AND (created_at, id) < (?, ?)");
            params.add(Timestamp.from(before));
            params.add(beforeId);
        }
        if (actorId != null) {
            sql.append(" AND actor_id = ?");
            params.add(actorId);
        }
        if (action != null) {
            sql.append(" AND action = ?");
            params.add(action);
        }
        if (resourceType != null) {
            sql.append(" AND resource_type = ?");
            params.add(resourceType);
        }
        sql.append(" ORDER BY created_at DESC, id DESC LIMIT ?");
        params.add(limit);
        return jdbc.sql(sql.toString())
                .params(params)
                .query((rows, row) -> new AuditLogEntity(
                        rows.getObject("id", UUID.class),
                        rows.getObject("actor_id", UUID.class),
                        rows.getString("action"),
                        rows.getString("resource_type"),
                        rows.getString("resource_id"),
                        rows.getString("request_id"),
                        rows.getString("ip"),
                        new Json(rows.getString("metadata")),
                        rows.getTimestamp("created_at").toInstant()))
                .list();
    }
}
