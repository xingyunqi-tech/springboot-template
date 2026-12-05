package tech.xingyunqi.template.sessions.persistence;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/** 每次签发的 refresh 的 SHA-256；已轮换的保留到会话过期，{@code gracePayload} 为宽限期内重放用的加密令牌对。 */
@Table("refresh_tokens")
public record RefreshTokenEntity(
        @Id @Nullable UUID id,
        UUID sessionId,
        byte[] tokenHash,
        @Nullable Instant rotatedAt,
        byte @Nullable [] gracePayload,
        @CreatedDate @Nullable Instant createdAt) {}
