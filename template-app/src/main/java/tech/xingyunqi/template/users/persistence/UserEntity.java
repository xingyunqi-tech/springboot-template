package tech.xingyunqi.template.users.persistence;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.annotation.Version;
import org.springframework.data.relational.core.mapping.MappedCollection;
import org.springframework.data.relational.core.mapping.Table;

/** 用户聚合：{@code users} 与其角色 {@code user_roles}；保存时整体重写角色，{@code version} 乐观锁防止覆盖并发修改。 */
@Table("users")
public record UserEntity(
        @Id @Nullable UUID id,
        @Nullable String email,
        @Nullable Instant emailVerifiedAt,
        @Nullable String phone,
        @Nullable String passwordHash,
        @Nullable String displayName,
        @Nullable UUID avatarFileId,
        String status,
        @MappedCollection(idColumn = "user_id") Set<UserRoleEntity> roles,
        @CreatedDate @Nullable Instant createdAt,
        @LastModifiedDate @Nullable Instant updatedAt,
        @Nullable Instant deletedAt,
        @Nullable Instant purgedAt,
        @Version @Nullable Long version) {

    public UserEntity {
        roles = Set.copyOf(roles);
    }
}
