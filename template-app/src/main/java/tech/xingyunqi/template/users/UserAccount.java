package tech.xingyunqi.template.users;

import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import tech.xingyunqi.template.platform.security.Role;
import tech.xingyunqi.template.sessions.SessionUser;

/** 登录判定所需的用户状态。 */
public record UserAccount(
        UUID id,
        @Nullable String email,
        @Nullable String phone,
        @Nullable String passwordHash,
        boolean emailVerified,
        boolean active,
        Set<Role> roles) {

    public UserAccount {
        roles = Set.copyOf(roles);
    }

    public SessionUser sessionUser() {
        return new SessionUser(id, roles, emailVerified, active);
    }
}
