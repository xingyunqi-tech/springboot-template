package tech.xingyunqi.template.users.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jdbc.repository.query.Modifying;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.ListCrudRepository;
import org.springframework.transaction.annotation.Transactional;

/** 返回 {@link UserEntity} 的查询在事务内执行，加载 {@code roles} 复用同一连接。 */
public interface UserRepository extends ListCrudRepository<UserEntity, UUID> {

    @Transactional(readOnly = true)
    Optional<UserEntity> findByIdAndDeletedAtIsNull(UUID id);

    @Transactional(readOnly = true)
    Optional<UserEntity> findByEmailAndDeletedAtIsNull(String email);

    @Transactional(readOnly = true)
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

    @Modifying
    /** 参数为 null 的字段保持不变。 */
    @Query("UPDATE users SET display_name = COALESCE(:displayName, display_name),"
            + " avatar_file_id = COALESCE(:avatarFileId, avatar_file_id), updated_at = :now, version = version + 1"
            + " WHERE id = :id AND deleted_at IS NULL")
    int updateProfile(UUID id, @Nullable String displayName, @Nullable UUID avatarFileId, Instant now);

    @Modifying
    @Query("UPDATE users SET updated_at = :now, version = version + 1 WHERE id = :id AND deleted_at IS NULL")
    int touch(UUID id, Instant now);

    @Modifying
    @Query("UPDATE users SET phone = :phone, updated_at = :now, version = version + 1"
            + " WHERE id = :id AND deleted_at IS NULL")
    int updatePhone(UUID id, String phone, Instant now);

    @Modifying
    @Query("UPDATE users SET status = :status, updated_at = :now, version = version + 1"
            + " WHERE id = :id AND deleted_at IS NULL")
    int updateStatus(UUID id, String status, Instant now);

    @Modifying
    @Query("UPDATE users SET deleted_at = :now, updated_at = :now, version = version + 1"
            + " WHERE id = :id AND deleted_at IS NULL")
    int softDelete(UUID id, Instant now);

    /** 清理完成后置空个人信息并写 {@code purged_at}。 */
    @Modifying
    @Query("UPDATE users SET email = NULL, phone = NULL, password_hash = NULL, display_name = NULL,"
            + " avatar_file_id = NULL, purged_at = :now, updated_at = :now, version = version + 1"
            + " WHERE id = :id AND deleted_at IS NOT NULL AND purged_at IS NULL")
    int markPurged(UUID id, Instant now);

    @Query("SELECT id FROM users WHERE deleted_at < :before AND purged_at IS NULL ORDER BY deleted_at LIMIT :limit")
    List<UUID> findPendingPurge(Instant before, int limit);

    @Query("SELECT EXISTS (SELECT 1 FROM users WHERE id = :id AND deleted_at IS NOT NULL AND purged_at IS NULL)")
    boolean isPendingPurge(UUID id);

    /** 除 {@code excluded} 外状态为 {@code active} 的未删除 admin 数量。 */
    @Query("SELECT count(*) FROM users u JOIN user_roles r ON r.user_id = u.id AND r.role = 'admin'"
            + " WHERE u.deleted_at IS NULL AND u.status = 'active' AND u.id <> :excluded")
    long countActiveAdminsExcept(UUID excluded);

    @Query("SELECT count(*) FROM users u JOIN user_roles r ON r.user_id = u.id AND r.role = 'admin'"
            + " WHERE u.deleted_at IS NULL AND u.status = 'active'")
    long countActiveAdmins();

    @Modifying
    @Query("DELETE FROM user_roles WHERE user_id = :userId")
    int deleteRoles(UUID userId);

    @Modifying
    @Query("INSERT INTO user_roles (user_id, role) VALUES (:userId, :role)")
    int insertRole(UUID userId, String role);
}
