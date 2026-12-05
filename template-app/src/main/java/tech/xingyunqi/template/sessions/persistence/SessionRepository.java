package tech.xingyunqi.template.sessions.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jdbc.repository.query.Modifying;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.ListCrudRepository;

public interface SessionRepository extends ListCrudRepository<SessionEntity, UUID> {

    @Query("SELECT * FROM sessions WHERE user_id = :userId AND revoked_at IS NULL AND expires_at > :now"
            + " ORDER BY last_active_at DESC")
    List<SessionEntity> findActiveByUserId(UUID userId, Instant now);

    /** 吊销该用户全部有效会话并返回其 id（用于写吊销键）。 */
    @Query("UPDATE sessions SET revoked_at = :now WHERE user_id = :userId AND revoked_at IS NULL"
            + " AND expires_at > :now RETURNING id")
    List<UUID> revokeAll(UUID userId, Instant now);

    /** 吊销该用户的一个有效会话，返回影响行数。 */
    @Modifying
    @Query("UPDATE sessions SET revoked_at = :now WHERE id = :id AND user_id = :userId AND revoked_at IS NULL")
    int revoke(UUID id, UUID userId, Instant now);

    /** 吊销除 {@code keep} 外的全部有效会话并返回其 id（用于写吊销键）。 */
    @Query("UPDATE sessions SET revoked_at = :now WHERE user_id = :userId AND revoked_at IS NULL"
            + " AND expires_at > :now AND id <> :keep RETURNING id")
    List<UUID> revokeAllExcept(UUID userId, UUID keep, Instant now);

    /** 锁定未吊销、未过期的会话行。 */
    @Query("SELECT * FROM sessions WHERE id = :id AND revoked_at IS NULL AND expires_at > :now FOR UPDATE")
    Optional<SessionEntity> lockActive(UUID id, Instant now);

    @Modifying
    @Query("UPDATE sessions SET last_active_at = :now, ip = :ip, user_agent = COALESCE(:userAgent, user_agent)"
            + " WHERE id = :id")
    int touch(UUID id, @Nullable String ip, @Nullable String userAgent, Instant now);

    @Modifying
    @Query("UPDATE sessions SET revoked_at = :now WHERE id = :id AND revoked_at IS NULL")
    int revokeById(UUID id, Instant now);

    @Modifying
    @Query("DELETE FROM sessions WHERE expires_at < :before")
    int deleteExpiredBefore(Instant before);
}
