package tech.xingyunqi.template.sessions.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.ListCrudRepository;

public interface RefreshTokenRepository extends ListCrudRepository<RefreshTokenEntity, UUID> {

    @Query("SELECT * FROM refresh_tokens WHERE token_hash = :tokenHash")
    Optional<RefreshTokenEntity> findByTokenHash(byte[] tokenHash);

    /** 锁定该行，使同一 refresh 的并发轮换串行化；须在事务内调用。 */
    @Query("SELECT * FROM refresh_tokens WHERE token_hash = :tokenHash FOR UPDATE")
    Optional<RefreshTokenEntity> lockByTokenHash(byte[] tokenHash);
}
