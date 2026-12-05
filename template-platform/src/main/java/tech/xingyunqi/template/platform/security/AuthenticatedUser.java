package tech.xingyunqi.template.platform.security;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** access 令牌中的身份（约定 §5.1 claims）。 */
public record AuthenticatedUser(UUID id, String sessionId, Set<Role> roles, boolean emailVerified, Instant authTime) {

    public AuthenticatedUser {
        roles = Set.copyOf(roles);
    }
}
