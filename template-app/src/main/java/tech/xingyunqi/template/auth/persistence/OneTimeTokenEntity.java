package tech.xingyunqi.template.auth.persistence;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/** 邮箱验证与找回密码的一次性令牌，只存 SHA-256。 */
@Table("one_time_tokens")
public record OneTimeTokenEntity(
        @Id @Nullable UUID id,
        UUID userId,
        String purpose,
        byte[] tokenHash,
        Instant expiresAt,
        @Nullable Instant usedAt,
        @CreatedDate @Nullable Instant createdAt) {}
