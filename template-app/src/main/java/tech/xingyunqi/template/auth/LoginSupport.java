package tech.xingyunqi.template.auth;

import org.springframework.stereotype.Component;
import tech.xingyunqi.template.platform.config.ConditionalOnText;
import tech.xingyunqi.template.platform.error.AppException;
import tech.xingyunqi.template.platform.error.ErrorCode;
import tech.xingyunqi.template.sessions.ClientInfo;
import tech.xingyunqi.template.sessions.IssuedTokens;
import tech.xingyunqi.template.sessions.SessionService;
import tech.xingyunqi.template.users.UserAccount;
import tech.xingyunqi.template.users.UserService;

/** 凭据已通过的账号：被禁用时 403 {@code auth.accountDisabled}，否则新建会话并返回登录响应。 */
@Component
@ConditionalOnText("app.auth.signing-key")
public class LoginSupport {

    private final SessionService sessions;
    private final UserService users;

    LoginSupport(SessionService sessions, UserService users) {
        this.sessions = sessions;
        this.users = users;
    }

    public LoginResult login(UserAccount account, ClientInfo client) {
        if (!account.active()) {
            throw new AppException(ErrorCode.AUTH_ACCOUNT_DISABLED);
        }
        IssuedTokens tokens = sessions.start(account.sessionUser(), client);
        return new LoginResult(tokens, users.get(account.id()));
    }
}
