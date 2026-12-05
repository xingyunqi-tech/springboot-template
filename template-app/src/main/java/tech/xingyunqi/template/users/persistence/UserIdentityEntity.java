package tech.xingyunqi.template.users.persistence;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

/** 第三方身份：{@code subject} 为 openid 或支付宝 user_id，微信另存 {@code unionId}。 */
@Table("user_identities")
public record UserIdentityEntity(
        @Id @Nullable UUID id,
        UUID userId,
        String provider,
        String subject,
        @Nullable String unionId,
        @CreatedDate @Nullable Instant createdAt) {}
