package tech.xingyunqi.template.platform.security;

import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;

/** 当前请求的身份。 */
public final class CurrentUser {

    /** 已认证请求的用户 id，供访问日志读取。 */
    public static final String USER_ID_ATTRIBUTE = CurrentUser.class.getName() + ".userId";

    private CurrentUser() {}

    public static Optional<AuthenticatedUser> optional() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication instanceof AccessTokenAuthentication token ? Optional.of(token.user()) : Optional.empty();
    }

    /** 未认证时 401 {@code common.unauthorized}。 */
    public static AuthenticatedUser require() {
        return optional().orElseThrow(() -> new AppException(ErrorCode.UNAUTHORIZED));
    }
}
