package tech.xingyunqi.template.users.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import tech.xingyunqi.template.users.User;

/** 约定 §11.4 {@code User}。 */
public record UserResponse(
        UUID id,
        @Nullable String email,
        boolean emailVerified,
        @Nullable String phone,
        @Nullable String displayName,
        @Nullable String avatarUrl,
        String status,
        List<String> roles,
        boolean hasPassword,
        Instant createdAt,
        Instant updatedAt) {

    public static UserResponse of(User user) {
        return new UserResponse(
                user.id(),
                user.email(),
                user.emailVerified(),
                user.phone(),
                user.displayName(),
                user.avatarUrl(),
                user.status(),
                user.roles(),
                user.hasPassword(),
                user.createdAt(),
                user.updatedAt());
    }
}
