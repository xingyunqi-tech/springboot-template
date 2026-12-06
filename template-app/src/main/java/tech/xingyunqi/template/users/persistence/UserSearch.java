package tech.xingyunqi.template.users.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tech.xingyunqi.template.platform.config.ConditionalOnText;

/** 约定 §11.3 {@code listUsers}：按条件分页查询未删除用户的 id。 */
@Component
@ConditionalOnText("app.auth.signing-key")
public class UserSearch {

    /** 筛选条件；{@code orderBy} 为已校验的列与方向。 */
    public record Criteria(
            @Nullable String keyword,
            @Nullable String status,
            @Nullable String role,
            List<String> orderBy) {}

    /** 本页 id 与总数。 */
    public record Page(List<UUID> ids, long total) {}

    private final JdbcClient jdbc;

    public UserSearch(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Page search(Criteria criteria, long offset, int limit) {
        StringBuilder where = new StringBuilder(" FROM users u WHERE u.deleted_at IS NULL");
        List<Object> params = new ArrayList<>();
        if (criteria.keyword() != null) {
            String pattern = "%" + escape(criteria.keyword()) + "%";
            where.append(" AND (u.email ILIKE ? OR u.phone LIKE ?" + " OR u.display_name ILIKE ?)");
            params.add(pattern);
            params.add(pattern);
            params.add(pattern);
        }
        if (criteria.status() != null) {
            where.append(" AND u.status = ?");
            params.add(criteria.status());
        }
        if (criteria.role() != null) {
            where.append(" AND EXISTS (SELECT 1 FROM user_roles r WHERE r.user_id = u.id AND r.role = ?)");
            params.add(criteria.role());
        }
        long total = jdbc.sql("SELECT count(*)" + where)
                .params(params)
                .query(Long.class)
                .single();
        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(limit);
        pageParams.add(offset);
        List<UUID> ids = jdbc.sql("SELECT u.id" + where + " ORDER BY " + String.join(", ", criteria.orderBy())
                        + ", u.id DESC LIMIT ? OFFSET ?")
                .params(pageParams)
                .query((rows, row) -> Objects.requireNonNull(rows.getObject(1, UUID.class)))
                .list();
        return new Page(ids, total);
    }

    static String escape(String keyword) {
        return keyword.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
