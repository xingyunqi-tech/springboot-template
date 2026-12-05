package tech.xingyunqi.template.platform.security;

import java.util.Collection;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** 已验证的 access 令牌；{@link #user()} 为解析后的身份。 */
public final class AccessTokenAuthentication extends JwtAuthenticationToken {

    private static final long serialVersionUID = 1L;

    private final transient AuthenticatedUser user;

    public AccessTokenAuthentication(
            Jwt jwt, Collection<? extends GrantedAuthority> authorities, AuthenticatedUser user) {
        super(jwt, authorities, user.id().toString());
        this.user = user;
    }

    public AuthenticatedUser user() {
        return user;
    }
}
