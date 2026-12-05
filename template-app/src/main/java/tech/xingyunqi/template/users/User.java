package tech.xingyunqi.template.users;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** 约定 §11.4 {@code User}。 */
public record User(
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

    public User {
        roles = List.copyOf(roles);
    }
}
