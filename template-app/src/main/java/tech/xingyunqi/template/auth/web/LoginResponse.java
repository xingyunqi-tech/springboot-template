package tech.xingyunqi.template.auth.web;

import tech.xingyunqi.template.auth.LoginResult;
import tech.xingyunqi.template.users.web.UserResponse;

/** 约定 §5.3 登录响应。 */
public record LoginResponse(
        String accessToken, String refreshToken, long expiresIn, String tokenType, UserResponse user) {

    public static LoginResponse of(LoginResult result) {
        return new LoginResponse(
                result.tokens().accessToken(),
                result.tokens().refreshToken(),
                result.tokens().expiresIn(),
                "Bearer",
                UserResponse.of(result.user()));
    }
}
