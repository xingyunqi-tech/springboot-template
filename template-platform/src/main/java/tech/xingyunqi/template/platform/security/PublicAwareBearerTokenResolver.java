package tech.xingyunqi.template.platform.security;

import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;

/** 公开接口不读取令牌，携带无效令牌也按匿名处理。 */
public final class PublicAwareBearerTokenResolver implements BearerTokenResolver {

    private final PublicEndpoints publicEndpoints;
    private final DefaultBearerTokenResolver delegate = new DefaultBearerTokenResolver();

    public PublicAwareBearerTokenResolver(PublicEndpoints publicEndpoints) {
        this.publicEndpoints = publicEndpoints;
    }

    @Override
    public @Nullable String resolve(HttpServletRequest request) {
        return publicEndpoints.matches(request) ? null : delegate.resolve(request);
    }
}
