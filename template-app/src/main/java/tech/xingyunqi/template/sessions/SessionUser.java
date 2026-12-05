package tech.xingyunqi.template.sessions;

import java.util.Set;
import java.util.UUID;
import tech.xingyunqi.template.platform.security.Role;

/** 签发 access 时取用的用户状态。 */
public record SessionUser(UUID id, Set<Role> roles, boolean emailVerified, boolean active) {

    public SessionUser {
        roles = Set.copyOf(roles);
    }
}
