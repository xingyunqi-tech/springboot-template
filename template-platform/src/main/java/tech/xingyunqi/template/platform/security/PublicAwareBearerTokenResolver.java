package tech.xingyunqi.template.platform.security;

import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;

/** 公开接口不读取令牌，携带无效令牌也按匿名处理；{@link OptionalAuthentication} 路由只接受能通过校验的令牌，失败原因记入请求属性。 */
public final class PublicAwareBearerTokenResolver implements BearerTokenResolver {

    private final PublicEndpoints publicEndpoints;
    private final JwtDecoder decoder;
    private final DefaultBearerTokenResolver delegate = new DefaultBearerTokenResolver();

    public PublicAwareBearerTokenResolver(PublicEndpoints publicEndpoints, JwtDecoder decoder) {
        this.publicEndpoints = publicEndpoints;
        this.decoder = decoder;
    }

    @Override
    public @Nullable String resolve(HttpServletRequest request) {
        if (publicEndpoints.matches(request)) {
            return null;
        }
        if (!publicEndpoints.optional(request)) {
            return delegate.resolve(request);
        }
        String token;
        try {
            token = delegate.resolve(request);
        } catch (RuntimeException e) {
            request.setAttribute(CurrentUser.TOKEN_FAILURE_ATTRIBUTE, new AppException(ErrorCode.UNAUTHORIZED));
            return null;
        }
        if (token == null) {
            return null;
        }
        try {
            decoder.decode(token);
            return token;
        } catch (JwtException e) {
            request.setAttribute(CurrentUser.TOKEN_FAILURE_ATTRIBUTE, failure(e));
            return null;
        }
    }

    private static AppException failure(JwtException error) {
        if (SecurityErrorHandlers.causedBy(error, RevocationCheckUnavailableException.class)) {
            return AppException.retryAfter(ErrorCode.SERVICE_UNAVAILABLE, 1);
        }
        return new AppException(
                SecurityErrorHandlers.expired(error) ? ErrorCode.AUTH_TOKEN_EXPIRED : ErrorCode.UNAUTHORIZED);
    }
}
