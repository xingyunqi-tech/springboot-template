package tech.xingyunqi.template.platform.security;

import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;

/** 当前请求的身份。 */
public final class CurrentUser {

    /** 已认证请求的用户 id，供访问日志读取。 */
    public static final String USER_ID_ATTRIBUTE = CurrentUser.class.getName() + ".userId";

    /** {@link OptionalAuthentication} 路由上令牌校验失败时的 {@link AppException}。 */
    static final String TOKEN_FAILURE_ATTRIBUTE = CurrentUser.class.getName() + ".tokenFailure";

    private CurrentUser() {}

    public static Optional<AuthenticatedUser> optional() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication instanceof AccessTokenAuthentication token ? Optional.of(token.user()) : Optional.empty();
    }

    /** 当前请求是否持有权限码 {@code authority}。 */
    public static boolean hasAuthority(String authority) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null
                && authentication.getAuthorities().stream()
                        .anyMatch(granted -> authority.equals(granted.getAuthority()));
    }

    /** 未认证时 401 {@code common.unauthorized}；{@link OptionalAuthentication} 路由上按令牌失败原因抛出。 */
    public static AuthenticatedUser require() {
        return optional().orElseThrow(CurrentUser::unauthenticated);
    }

    private static AppException unauthenticated() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        Object failure = attributes == null
                ? null
                : attributes.getAttribute(TOKEN_FAILURE_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        return failure instanceof AppException error ? error : new AppException(ErrorCode.UNAUTHORIZED);
    }
}
