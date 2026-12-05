package tech.xingyunqi.template.auth.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jdbc.repository.query.Modifying;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.ListCrudRepository;

public interface OneTimeTokenRepository extends ListCrudRepository<OneTimeTokenEntity, UUID> {

    @Query("SELECT * FROM one_time_tokens WHERE token_hash = :tokenHash")
    Optional<OneTimeTokenEntity> findByTokenHash(byte[] tokenHash);

    /** 签发同类新令牌前，把该用户未使用的旧令牌置为已用。 */
    @Modifying
    @Query("UPDATE one_time_tokens SET used_at = :now"
            + " WHERE user_id = :userId AND purpose = :purpose AND used_at IS NULL")
    int invalidate(UUID userId, String purpose, Instant now);

    /** 一次性消费：只有未使用且未过期的令牌更新成功。 */
    @Modifying
    @Query("UPDATE one_time_tokens SET used_at = :now WHERE id = :id AND used_at IS NULL AND expires_at > :now")
    int consume(UUID id, Instant now);

    @Modifying
    @Query("DELETE FROM one_time_tokens WHERE expires_at < :before")
    int deleteExpiredBefore(Instant before);
}
