package tech.xingyunqi.template.users.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jdbc.repository.query.Modifying;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.ListCrudRepository;

public interface UserRepository extends ListCrudRepository<UserEntity, UUID> {

    Optional<UserEntity> findByIdAndDeletedAtIsNull(UUID id);

    Optional<UserEntity> findByEmailAndDeletedAtIsNull(String email);

    Optional<UserEntity> findByPhoneAndDeletedAtIsNull(String phone);

    boolean existsByEmailAndDeletedAtIsNull(String email);

    boolean existsByPhoneAndDeletedAtIsNull(String phone);

    @Modifying
    @Query("UPDATE users SET email_verified_at = :now, updated_at = :now, version = version + 1"
            + " WHERE id = :id AND deleted_at IS NULL AND email_verified_at IS NULL")
    int markEmailVerified(UUID id, Instant now);

    @Modifying
    @Query("UPDATE users SET password_hash = :passwordHash, updated_at = :now, version = version + 1"
            + " WHERE id = :id AND deleted_at IS NULL")
    int updatePassword(UUID id, String passwordHash, Instant now);

    /** 事务级 advisory lock，事务结束时释放；用于先查后插的唯一性检查。 */
    @Query("SELECT count(*) FROM pg_advisory_xact_lock(hashtextextended(:key, 0))")
    long lock(String key);
}
