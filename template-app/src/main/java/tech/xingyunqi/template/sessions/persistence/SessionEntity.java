package tech.xingyunqi.template.sessions.persistence;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/** 会话：{@code expiresAt} = 登录时间 + {@code AUTH_REFRESH_TTL}，轮换不延长。 */
@Table("sessions")
public record SessionEntity(
        @Id @Nullable UUID id,
        UUID userId,
        @Nullable String userAgent,
        @Nullable String ip,
        Instant authenticatedAt,
        Instant lastActiveAt,
        Instant expiresAt,
        @Nullable Instant revokedAt,
        @CreatedDate @Nullable Instant createdAt) {}
