package tech.xingyunqi.template.platform.security;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

/** {@code roles} claim → 角色 → 本服务权限码（{@code GrantedAuthority}），另加 {@code ROLE_<code>}。 */
public final class AccessTokenConverter implements Converter<Jwt, AccessTokenAuthentication> {

    private final PermissionRegistry permissions;

    public AccessTokenConverter(PermissionRegistry permissions) {
        this.permissions = permissions;
    }

    @Override
    public AccessTokenAuthentication convert(Jwt jwt) {
        AuthenticatedUser user = user(jwt);
        List<GrantedAuthority> authorities = new ArrayList<>();
        for (Role role : user.roles()) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role.code()));
        }
        for (String code : permissions.permissionsOf(user.roles())) {
            authorities.add(new SimpleGrantedAuthority(code));
        }
        return new AccessTokenAuthentication(jwt, authorities, user);
    }

    static AuthenticatedUser user(Jwt jwt) {
        try {
            String subject = jwt.getSubject();
            String sid = jwt.getClaimAsString("sid");
            if (subject == null || sid == null) {
                throw new InvalidBearerTokenException("sub and sid are required");
            }
            Set<Role> roles = EnumSet.noneOf(Role.class);
            List<String> codes = jwt.getClaimAsStringList("roles");
            if (codes != null) {
                for (String code : codes) {
                    Role.fromCode(code).ifPresent(roles::add);
                }
            }
            Boolean verified = jwt.getClaimAsBoolean("email_verified");
            Object authTime = jwt.getClaim("auth_time");
            Instant authenticatedAt = authTime instanceof Number seconds
                    ? Instant.ofEpochSecond(seconds.longValue())
                    : authTime instanceof Instant instant ? instant : Instant.EPOCH;
            return new AuthenticatedUser(
                    UUID.fromString(subject), sid, roles, Boolean.TRUE.equals(verified), authenticatedAt);
        } catch (IllegalArgumentException e) {
            throw new InvalidBearerTokenException("Malformed access token claims", e);
        }
    }
}
